package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.map
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SkipSpan
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.VideoAudio
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.model.parseWebUrl
import moe.boundless.data.sources.embed.EmbedEntry
import moe.boundless.data.sources.embed.EmbedOpener
import moe.boundless.data.sources.embed.EmbedStreams
import moe.boundless.data.sources.embed.VideoItem
import moe.boundless.data.sources.embed.expandEmbeds
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.images.ImageAgentMemory
import moe.boundless.data.sources.images.USER_AGENT_HEADER

/**
 * One installed source's client: asks its [engine] and reshapes the JSON it returns into domain types. A result of the
 * wrong shape is [AppError.Parse]; an item of a list that cannot be read is skipped and the rest are kept. Failures of
 * the call itself come from the engine as they are.
 *
 * [background] outlives a call and dies with the engine. It runs the refresh of a stale cached chapter and the cache
 * write after a fetch, which nobody waits for.
 */
internal class InstalledSourceClient(
    private val engine: SourceEngine,
    private val sourceName: String,
    private val cache: ChapterContentCache,
    private val errorLog: ErrorLog,
    private val background: CoroutineScope,
    private val imageAgents: ImageAgentMemory = ImageAgentMemory.None,
    private val books: BookResolver = BookResolver.None,
    private val clearance: StreamClearance = StreamClearance.None,
    private val embeds: EmbedStreams = EmbedStreams.None,
    private val opener: EmbedOpener = EmbedOpener.None,
) : SourceClient {
    private val declaredTags = DeclaredTags(engine)
    private val declaredSorts = DeclaredTags(engine, method = "getSortOptions")
    private val similar = SimilarTitles(engine.sourceId, declaredTags, errorLog, ::search)
    private var hasChapterDates: Boolean? = null

    // One call in the air per title: a second caller (the series page and a merged view, a download pass and the page) shares it.
    private class Flight<T>(
        val deferred: Deferred<Outcome<T>>,
    ) {
        var waiters = 0
    }

    // Not the engine's scope: a call that was running when the engine closed finishes there, and its callers get its answer.
    private val flightScope = CoroutineScope(SupervisorJob() + background.coroutineContext.minusKey(Job))
    private val flightLock = Mutex()
    private val detailsFlights = HashMap<String, Flight<SourceManga>>()
    private val chapterFlights = HashMap<String, Flight<List<SourceChapter>>>()

    /**
     * Runs [call] once for [key] however many callers ask while it is in the air. It runs on its own scope, so a caller that goes
     * away takes only its own wait with it; the call is cancelled when the last caller has gone. A call that is over is not joined.
     */
    private suspend fun <T> joined(
        flights: MutableMap<String, Flight<T>>,
        key: String,
        call: suspend () -> Outcome<T>,
    ): Outcome<T> {
        val flight =
            flightLock.withLock {
                val held =
                    flights[key] ?: run {
                        lateinit var made: Flight<T>
                        made =
                            Flight(
                                flightScope.async(start = CoroutineStart.LAZY) {
                                    try {
                                        call()
                                    } finally {
                                        withContext(NonCancellable) {
                                            flightLock.withLock {
                                                if (flights[key] ===
                                                    made
                                                ) {
                                                    flights.remove(key)
                                                }
                                            }
                                        }
                                    }
                                },
                            )
                        flights[key] = made
                        made
                    }
                held.waiters += 1
                held
            }
        try {
            flight.deferred.start()
            return flight.deferred.await()
        } catch (cancelled: CancellationException) {
            // The engine closed under the call: its caller is still alive and gets a failure, as a closed engine always answered.
            if (!currentCoroutineContext().isActive) throw cancelled
            return Outcome.Failure(AppError.Source("${engine.sourceId} was closed during the call."))
        } finally {
            withContext(NonCancellable) {
                flightLock.withLock {
                    flight.waiters -= 1
                    if (flight.waiters == 0 && !flight.deferred.isCompleted) {
                        if (flights[key] === flight) flights.remove(key)
                        flight.deferred.cancel()
                    }
                }
            }
        }
    }

    override val sourceId: String get() = engine.sourceId

    override val feeds: List<SourceFeed> get() = engine.feeds

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
        val metadata =
            try {
                query.metadata?.let { Json.parseToJsonElement(it) }?.takeUnless { it is JsonNull }
            } catch (_: SerializationException) {
                return Outcome.Failure(AppError.InvalidInput("The paging state of this search is not valid."))
            }
        return when (val result = engine.call(SEARCH, listOf(searchRequest(query), metadata))) {
            is Outcome.Failure -> result
            is Outcome.Success -> searchPage(result.value)
        }
    }

    override suspend fun searchTags(): Outcome<List<SearchTag>> = declaredTags.load().map { entries -> entries.mapNotNull(::searchTag) }

    override suspend fun sortOptions(): Outcome<List<SortOption>> =
        declaredSorts.load().map { entries -> entries.mapNotNull(::searchTag).map { SortOption(it.id, it.label) }.distinctBy { it.id } }

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = Outcome.Success(similar.find(manga, feed, limit))

    override suspend fun details(mangaId: String): Outcome<SourceManga> = joined(detailsFlights, mangaId) { loadDetails(mangaId) }

    private suspend fun loadDetails(mangaId: String): Outcome<SourceManga> =
        when (val result = engine.call(DETAILS, listOf(JsonPrimitive(mangaId)))) {
            is Outcome.Failure -> {
                result
            }

            is Outcome.Success -> {
                val info = (result.value as? JsonObject)?.get("mangaInfo") as? JsonObject
                val manga = info?.let { JsonSourceMapper.manga(withMangaId(it, mangaId)) }
                if (manga == null) {
                    unreadable(DETAILS)
                } else {
                    background.launch { cache.writeDetails(engine.sourceId, mangaId, info.toString()) }
                    Outcome.Success(withFallback(manga))
                }
            }
        }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> = joined(chapterFlights, mangaId) { loadChapters(mangaId) }

    private suspend fun loadChapters(mangaId: String): Outcome<List<SourceChapter>> =
        when (val result = engine.call(CHAPTERS, listOf(JsonPrimitive(mangaId)))) {
            is Outcome.Failure -> {
                result
            }

            is Outcome.Success -> {
                val list = result.value as? JsonArray
                if (list == null) {
                    unreadable(CHAPTERS)
                } else {
                    // Kept before the call returns, and even if the caller goes away: a library update check reads "this title's list is
                    // kept" from this write, so a write still queued when the next check starts would ask the same title again.
                    keepChapters(mangaId, list.toString())
                    Outcome.Success(list.mapNotNull { (it as? JsonObject)?.let(JsonSourceMapper::chapter) })
                }
            }
        }

    // A cache that fails must not fail the source's answer.
    private suspend fun keepChapters(
        mangaId: String,
        json: String,
    ) {
        try {
            withContext(NonCancellable) { cache.writeChapters(engine.sourceId, mangaId, json) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            warn("chapters could not be kept: ${failure.message}")
        }
    }

    override suspend fun cachedDetails(mangaId: String): SourceManga? {
        val json = cache.readSnapshot(engine.sourceId, mangaId)?.detailsJson ?: return null
        val info = parseKept(json) as? JsonObject ?: return null
        return JsonSourceMapper.manga(withMangaId(info, mangaId))?.let { withFallback(it) }
    }

    override suspend fun cachedChapters(mangaId: String): List<SourceChapter>? {
        val json = cache.readSnapshot(engine.sourceId, mangaId)?.chaptersJson ?: return null
        val list = parseKept(json) as? JsonArray ?: return null
        return list.mapNotNull { (it as? JsonObject)?.let(JsonSourceMapper::chapter) }.takeIf { it.isNotEmpty() }
    }

    // A kept answer that cannot be read is a miss, never an error.
    private fun parseKept(json: String) =
        try {
            Json.parseToJsonElement(json)
        } catch (_: SerializationException) {
            null
        }

    override suspend fun videos(
        mangaId: String,
        chapterId: String,
    ): Outcome<List<VideoStream>> =
        // Streams are asked for when the viewer presses play, so a check on the way may open the browser for them. The embed
        // pages are opened inside the same call, so they carry the mark too.
        withContext(ViewerInitiated) {
            when (val result = engine.call(VIDEOS, listOf(JsonPrimitive(mangaId), JsonPrimitive(chapterId)))) {
                is Outcome.Failure -> {
                    result
                }

                is Outcome.Success -> {
                    val list = result.value as? JsonArray
                    if (list == null) {
                        unreadable(VIDEOS)
                    } else {
                        val items = list.mapNotNull { (it as? JsonObject)?.let(::videoItem) }
                        when (val expanded = expandEmbeds(sourceId, items, embeds, ::warn)) {
                            is Outcome.Failure -> {
                                expanded
                            }

                            // A host the engine has cleared stays cleared for the player's own requests (see StreamClearance).
                            is Outcome.Success -> {
                                Outcome.Success(expanded.value.map { clearance.apply(sourceId, it) })
                            }
                        }
                    }
                }
            }
        }

    override suspend fun openEmbed(pending: VideoStream): Outcome<List<VideoStream>> {
        if (!pending.isPendingEmbed) return Outcome.Failure(AppError.InvalidInput("This stream is not a player page."))
        // The viewer chose this stream, so a check on the way may open the browser, as for videos.
        return withContext(ViewerInitiated) {
            when (val opened = opener.open(sourceId, pending)) {
                is Outcome.Failure -> opened
                is Outcome.Success -> Outcome.Success(opened.value.map { clearance.apply(sourceId, it) })
            }
        }
    }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> {
        if (!supportsChapterDates()) return Outcome.Success(null)
        return when (val result = engine.call(DATES, listOf(JsonPrimitive(mangaId)))) {
            is Outcome.Failure -> {
                result
            }

            is Outcome.Success -> {
                val raw = result.value as? JsonObject ?: return Outcome.Success(null)
                val dates = JsonSourceMapper.chapterDates(raw)
                if (dates == null) unreadable(DATES) else Outcome.Success(dates)
            }
        }
    }

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        if (!bypassCache) {
            val cached = readCache(mangaId, chapterId)
            if (cached != null) {
                if (!cached.isStale) return Outcome.Success(cached.content)
                // A novel's text does not expire, so a stale copy is served now and asked for again behind the reader.
                if (cached.content.text != null) {
                    refreshInBackground(mangaId, chapterId)
                    return Outcome.Success(cached.content)
                }
                // A comic's page addresses can be signed and short lived, so a stale list is asked of the source first. The old list
                // answers only when the source cannot (offline, down), which is when it still has pictures cached to show.
                return askAgainOrKeep(mangaId, chapterId, cached.content)
            }
        }
        return fetchAndCache(mangaId, chapterId)
    }

    private suspend fun fetchAndCache(
        mangaId: String,
        chapterId: String,
    ): Outcome<ChapterContent> =
        when (val result = engine.call(PAGES, listOf(JsonPrimitive(mangaId), JsonPrimitive(chapterId)))) {
            is Outcome.Failure -> {
                result
            }

            is Outcome.Success -> {
                val content = (result.value as? JsonObject)?.let(JsonSourceMapper::chapterContent)
                if (content == null) {
                    unreadable(PAGES)
                } else if (content.book != null) {
                    openBook(mangaId, chapterId, content)
                } else {
                    val withHeaders = withFallbackPages(content)
                    writeInBackground(mangaId, chapterId, withHeaders)
                    Outcome.Success(withHeaders)
                }
            }
        }

    /**
     * A chapter that is a book file (an EPUB, a MOBI or a PDF) is downloaded and read into pages or text, and that is what is cached
     * and shown. When the file cannot be opened (no resolver in this graph, a download that failed, a format the app does not read)
     * the chapter keeps the notice its source wrote as [ChapterContent.text], the reason goes to the log, and nothing is cached, so
     * the next open tries again. A source that sent a book and no notice fails with the reason.
     */
    private suspend fun openBook(
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ): Outcome<ChapterContent> {
        val book = content.book ?: return Outcome.Success(content)
        val opened =
            try {
                books.resolve(sourceId, mangaId, chapterId, book)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                Outcome.Failure(AppError.Source(failure.message ?: "The book could not be opened."))
            }
        return when (opened) {
            is Outcome.Success -> {
                writeInBackground(mangaId, chapterId, opened.value)
                opened
            }

            is Outcome.Failure -> {
                warn("chapterPages could not open the book of $chapterId: ${opened.error.message}")
                val notice = content.text
                if (notice.isNullOrBlank()) opened else Outcome.Success(content.copy(book = null))
            }
        }
    }

    private suspend fun askAgainOrKeep(
        mangaId: String,
        chapterId: String,
        kept: ChapterContent,
    ): Outcome<ChapterContent> {
        val reason =
            try {
                when (val fresh = fetchAndCache(mangaId, chapterId)) {
                    is Outcome.Success -> return fresh
                    is Outcome.Failure -> fresh.error.message
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                failure.message ?: "unknown error"
            }
        warn("chapterPages kept the cached list: $reason")
        return Outcome.Success(kept)
    }

    /** A cache that cannot be read is a miss: the source is asked, and the reader never sees the cache's trouble. */
    private suspend fun readCache(
        mangaId: String,
        chapterId: String,
    ): CachedChapterContent? =
        try {
            cache.read(sourceId, mangaId, chapterId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            warn("chapterPages could not read its cache: ${failure.message ?: "unknown error"}")
            null
        }

    private fun refreshInBackground(
        mangaId: String,
        chapterId: String,
    ) {
        inBackground("chapterPages refresh failed") {
            val outcome = fetchAndCache(mangaId, chapterId)
            if (outcome is Outcome.Failure) warn("chapterPages refresh failed: ${outcome.error.message}")
        }
    }

    private fun writeInBackground(
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ) {
        inBackground("chapterPages could not be cached") { cache.write(sourceId, mangaId, chapterId, content) }
    }

    /** Runs [work] on the scope that dies with the engine. Whatever it throws is a warning, never a crash. */
    private fun inBackground(
        failure: String,
        work: suspend () -> Unit,
    ) {
        background.launch {
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") thrown: Exception,
            ) {
                warn("$failure: ${thrown.message ?: "unknown error"}")
            }
        }
    }

    private suspend fun searchPage(raw: JsonElement?): Outcome<SourceSearchPage> {
        val page = raw as? JsonObject ?: return unreadable(SEARCH)
        val results = page["results"] as? JsonArray ?: return unreadable(SEARCH)
        val metadata =
            when (val state = page["metadata"]) {
                null, is JsonNull -> null
                is JsonObject -> state.toString()
                else -> return unreadable(SEARCH)
            }
        val mangas = results.mapNotNull { (it as? JsonObject)?.let(JsonSourceMapper::manga)?.let { manga -> withFallback(manga) } }
        return Outcome.Success(SourceSearchPage(results = mangas, metadata = metadata))
    }

    private suspend fun supportsChapterDates(): Boolean = hasChapterDates ?: engine.hasMethod(DATES).also { hasChapterDates = it }

    /** The headers that worked for the cover's origin, for a source that sends them on its calls but not on its images. */
    private suspend fun withFallback(manga: SourceManga): SourceManga {
        val image = manga.image ?: return manga
        val filled = manga.withFallbackHeaders(knownHeadersFor(image))
        learnImageAgent(image, filled)
        return filled
    }

    /**
     * Remembers the `User-Agent` the title declares for its cover's host, or that it declares none there. The titles a library or
     * History keeps hold no agent of their own, and the resolver sends them out with this one (ADR 0011, rule 5).
     */
    private suspend fun learnImageAgent(
        image: String,
        manga: SourceManga,
    ) {
        val origin = parseWebUrl(image)?.origin ?: return
        val agent =
            manga.headers
                ?.entries
                ?.firstOrNull { it.key.equals(USER_AGENT_HEADER, ignoreCase = true) }
                ?.value
        imageAgents.learn(sourceId, origin, agent)
    }

    private suspend fun withFallbackPages(content: ChapterContent): ChapterContent {
        if (content.headers != null) return content
        val first = content.pages.firstOrNull() ?: return content
        return content.withFallbackHeaders(knownHeadersFor(first))
    }

    private suspend fun knownHeadersFor(url: String): Map<String, String>? = parseWebUrl(url)?.let { engine.knownHeaders(it.origin) }

    private fun unreadable(method: String) =
        Outcome.Failure(AppError.Parse("$sourceName returned something the app cannot read for $method."))

    private fun warn(message: String) {
        errorLog.record("Extension \"$sourceId\".$message", LogLevel.Warning, source = sourceId)
    }

    private companion object {
        const val SEARCH = "getSearchResults"
        const val DETAILS = "getMangaDetails"
        const val CHAPTERS = "getChapters"
        const val DATES = "getChapterDates"
        const val PAGES = "getChapterDetails"
        const val VIDEOS = "getVideos"
    }
}

/**
 * The request a source's `getSearchResults` reads. Tag ids (`includedTags`, and `excludedTags` for the ones to leave out) go in as `{id, label}` pairs, the shape every source reads its
 * genre filter from, with the id also as the label. `medium` is only sent for a catalog the source can tell apart.
 */
private fun searchRequest(query: SourceSearchQuery): JsonObject =
    buildJsonObject {
        query.title?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
        put("feed", query.feed)
        if (query.includedTagIds.isNotEmpty()) {
            put(
                "includedTags",
                buildJsonArray {
                    for (id in query.includedTagIds) {
                        add(
                            buildJsonObject {
                                put("id", id)
                                put("label", id)
                            },
                        )
                    }
                },
            )
        }
        if (query.excludedTagIds.isNotEmpty()) {
            put(
                "excludedTags",
                buildJsonArray {
                    for (id in query.excludedTagIds) {
                        add(
                            buildJsonObject {
                                put("id", id)
                                put("label", id)
                            },
                        )
                    }
                },
            )
        }
        query.sortId?.takeIf { it.isNotEmpty() }?.let { put("sortId", it) }
        when (query.medium) {
            SourceMedium.Comics -> put("medium", "comics")
            SourceMedium.Novel -> put("medium", "novel")
            SourceMedium.Video -> put("medium", "anime")
            SourceMedium.Both, null -> Unit
        }
    }

/**
 * One entry of `getSearchTags()` as a tag the reader can choose. An entry without a usable id cannot be sent back as a
 * filter, so it is skipped. The label is `label`, else `name`, else the id itself: a tag the source forgot to name still
 * filters and shows what it is.
 */
private fun searchTag(entry: JsonObject): SearchTag? {
    val id = entry["id"].idOrNull()?.takeIf { it.isNotBlank() } ?: return null
    val label = entry.shownText("label") ?: entry.shownText("name") ?: id
    return SearchTag(id = id, label = label)
}

/** The text of a field that holds a single value, or null when it is missing, null, blank or not a single value. */
private fun JsonObject.shownText(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.takeIf { it.isNotBlank() }

/**
 * `mangaInfo` never carries its own id back, since the caller already gave one going in. A source that does send its own
 * is still trusted over the argument.
 */
private fun withMangaId(
    info: JsonObject,
    mangaId: String,
): JsonObject {
    val own = info["mangaId"]
    return if (own == null || own is JsonNull) JsonObject(info + ("mangaId" to JsonPrimitive(mangaId))) else info
}

/** An entry of `getVideos`: an embed page for the app to open, or a stream. Without a web address an entry is dropped. */
private fun videoItem(entry: JsonObject): VideoItem? =
    if (entry.shownText("type")?.lowercase() == VideoStream.EMBED_TYPE) {
        embedEntry(entry)?.let(VideoItem::Embed)
    } else {
        videoStream(entry)?.let(VideoItem::Plain)
    }

private fun embedEntry(entry: JsonObject): EmbedEntry? {
    // A scheme relative address (`//ok.ru/videoembed/1`) is what a page's iframe often holds.
    val raw = entry.shownText("url")?.trim() ?: return null
    val url = if (raw.startsWith("//")) "https:$raw" else raw
    return EmbedEntry(
        url = url,
        label = entry.shownText("quality") ?: entry.shownText("label") ?: "Stream",
        headers = entryHeaders(entry),
        subtitles = entrySubtitles(entry),
        intro = skipSpan(entry["intro"]),
        outro = skipSpan(entry["outro"]),
        server = entryServer(entry),
    )
}

/** The `server` of an entry: trimmed, and null when it is absent or blank. */
private fun entryServer(entry: JsonObject): String? = entry.shownText("server")?.trim()?.takeIf { it.isNotEmpty() }

private fun entryHeaders(entry: JsonObject): Map<String, String> =
    (entry["headers"] as? JsonObject)
        ?.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.let { key to it } }
        ?.toMap()
        .orEmpty()

private fun entrySubtitles(entry: JsonObject): List<VideoSubtitle> =
    (entry["subtitles"] as? JsonArray)
        ?.mapNotNull { item ->
            val file = item as? JsonObject ?: return@mapNotNull null
            val address = file.shownText("url") ?: return@mapNotNull null
            VideoSubtitle(
                url = address,
                label = file.shownText("label") ?: file.shownText("language") ?: "Subtitles",
                language = file.shownText("language") ?: "",
                format = file.shownText("format")?.lowercase()?.takeIf { it in SUBTITLE_FORMATS },
                offsetMillis = subtitleOffset(file["offset"]),
            )
        }.orEmpty()

/** One entry of `getVideos`: a stream with the headers it needs, its subtitle files and the spans to skip. Without a web address it is dropped. */
private fun videoStream(entry: JsonObject): VideoStream? {
    val url = entry.shownText("url")?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
    return VideoStream(
        url = url,
        label = entry.shownText("quality") ?: entry.shownText("label") ?: "Stream",
        headers = entryHeaders(entry),
        subtitles = entrySubtitles(entry),
        intro = skipSpan(entry["intro"]),
        outro = skipSpan(entry["outro"]),
        audio =
            (entry["audio"] as? JsonArray)
                ?.mapNotNull { item ->
                    val file = item as? JsonObject ?: return@mapNotNull null
                    val address =
                        file.shownText("url")?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return@mapNotNull null
                    VideoAudio(address, file.shownText("label") ?: file.shownText("language") ?: "Audio", file.shownText("language") ?: "")
                }.orEmpty(),
        type = entry.shownText("type")?.lowercase()?.takeIf { it in STREAM_TYPES },
        server = entryServer(entry),
        hlsKey = entryHlsKey(entry),
    )
}

/** The `hlsKey` of an entry: exactly 32 hex characters (a 16 byte key), lower cased, else null. Anything else is dropped, never guessed at. */
internal fun entryHlsKey(entry: JsonObject): String? =
    entry.shownText("hlsKey")?.trim()?.lowercase()?.takeIf { key ->
        key.length == HLS_KEY_HEX_LENGTH &&
            key.all { it in '0'..'9' || it in 'a'..'f' }
    }

private const val HLS_KEY_HEX_LENGTH = 32

private val STREAM_TYPES = setOf("hls", "mp4", "dash", "mkv", "auto", VideoStream.EMBED_TYPE)

private val SUBTITLE_FORMATS = setOf("vtt", "srt", "ass", "ssa")

/**
 * The `offset` of a subtitle entry: a whole number of milliseconds, positive for later. Anything that is not a finite number, or that is
 * past [VideoSubtitle.MAX_OFFSET_MILLIS] either way, is 0 (the file is shown as it is).
 */
internal fun subtitleOffset(element: JsonElement?): Int {
    val number = (element as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content?.toDoubleOrNull() ?: return 0
    if (!number.isFinite()) return 0
    val millis = kotlin.math.round(number)
    return if (kotlin.math.abs(millis) <= VideoSubtitle.MAX_OFFSET_MILLIS) millis.toInt() else 0
}

/** `intro` and `outro` of getVideos are in milliseconds, as every video source sends them; the player works in seconds. */
private fun skipSpan(element: JsonElement?): SkipSpan? {
    val obj = element as? JsonObject ?: return null
    val start = (obj["start"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
    val end = (obj["end"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
    return if (end > start) SkipSpan(start / 1000.0, end / 1000.0) else null
}
