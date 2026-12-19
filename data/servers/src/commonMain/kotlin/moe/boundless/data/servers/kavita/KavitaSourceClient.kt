package moe.boundless.data.servers.kavita

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.servers.ServerLibrary
import moe.boundless.data.servers.sync.FinishedBook
import moe.boundless.data.servers.sync.FinishedSeen
import moe.boundless.data.sources.runtime.SourceClient
import kotlin.time.Instant

/**
 * The [SourceClient] of one Kavita server. No login is ever put into a title, a chapter or a page address: covers and pages are plain
 * addresses on the server, and the loaders add the login at fetch time for that origin (see `ServerAuth`).
 */
internal class KavitaSourceClient(
    override val sourceId: String,
    private val api: KavitaApi,
    private val libraries: List<ServerLibrary>,
    private val seen: FinishedSeen? = null,
) : SourceClient {
    override val feeds: List<SourceFeed> =
        listOf(
            SourceFeed(FEED_RECENT, "Latest"),
            SourceFeed(FEED_UPDATED, "Updated"),
            SourceFeed(FEED_ON_DECK, "On Deck"),
            SourceFeed(FEED_ALL, "All Series"),
        ) + libraries.map { SourceFeed(LIBRARY_PREFIX + it.id, "Library: ${it.name}") }

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
        val page = pageOf(query.metadata)
        val text = query.title?.trim().orEmpty()
        val libraryId = query.feed.takeIf { it.startsWith(LIBRARY_PREFIX) }?.removePrefix(LIBRARY_PREFIX)
        if (text.isNotEmpty()) return find(text, libraryId)
        return when {
            query.feed == FEED_ON_DECK -> listed(api.onDeck(page, PAGE_SIZE), page) { bare(it.id, it.name) }
            query.feed == FEED_UPDATED -> listed(api.recentlyUpdated(page, PAGE_SIZE), page) { bare(it.seriesId, it.seriesName) }
            query.feed == FEED_ALL || libraryId != null -> listed(api.allSeries(page, PAGE_SIZE, libraryId), page) { bare(it.id, it.name) }
            else -> listed(api.recentlyAdded(page, PAGE_SIZE), page) { bare(it.id, it.name) }
        }
    }

    private suspend fun find(
        text: String,
        libraryId: String?,
    ): Outcome<SourceSearchPage> =
        when (val answer = api.search(text)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                val found = answer.value.series.filter { libraryId == null || it.libraryId.toString() == libraryId }
                Outcome.Success(SourceSearchPage(found.map { bare(it.seriesId, it.name) }, null))
            }
        }

    private fun <T> listed(
        answer: Outcome<KavitaListing<T>>,
        page: Int,
        map: (T) -> SourceManga,
    ): Outcome<SourceSearchPage> =
        when (answer) {
            is Outcome.Failure -> answer
            is Outcome.Success -> Outcome.Success(SourceSearchPage(answer.value.items.map(map), next(page, answer.value.last)))
        }

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = Outcome.Success(emptyList())

    override suspend fun details(mangaId: String): Outcome<SourceManga> {
        val series =
            when (val answer = api.series(mangaId)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        val metadata =
            when (val answer = api.metadata(mangaId)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        val volumes =
            when (val answer = api.volumes(mangaId)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        val chapters = volumes.flatMap { it.chapters }
        report(mangaId, chapters)
        val novel = chapters.isNotEmpty() && chapters.all { it.kind == KavitaFormat.EPUB }
        return Outcome.Success(
            SourceManga(
                mangaId = mangaId,
                title = series.name.ifBlank { series.localizedName },
                image = api.seriesCoverUrl(mangaId),
                headers = null,
                summary = metadata.summary.ifBlank { null },
                tags = (metadata.genres.map { it.text } + metadata.tags.map { it.text }).filter { it.isNotBlank() }.distinct(),
                chapterCount = chapters.size,
                completed = metadata.publicationStatus == STATUS_COMPLETED || metadata.publicationStatus == STATUS_ENDED,
                publisher =
                    metadata.publishers
                        .firstOrNull()
                        ?.text
                        ?.ifBlank { null },
                status = statusWord(metadata.publicationStatus),
                contentRating = if (metadata.ageRating >= ADULT_RATING) ContentRating.Mature else null,
                medium = if (novel) SourceMedium.Novel else SourceMedium.Comics,
                author =
                    metadata.writers
                        .map { it.text }
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(", ")
                        .ifBlank { null },
                communityRating = null,
                volumesId = null,
            ),
        )
    }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> =
        when (val answer = api.volumes(mangaId)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                report(mangaId, answer.value.flatMap { it.chapters })
                Outcome.Success(chaptersOf(answer.value))
            }
        }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = Outcome.Success(null)

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        val info =
            when (val answer = api.chapterInfo(chapterId)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        return when {
            KavitaFormat.isBook(info.seriesFormat) -> {
                Outcome.Success(ChapterContent(emptyList(), headers = null, text = null, book = BookFile(api.fileUrl(chapterId), null)))
            }

            KavitaFormat.isPages(info.seriesFormat) || info.pages > 0 -> {
                if (info.pages <= 0) {
                    Outcome.Failure(AppError.Source(NO_PAGES))
                } else {
                    Outcome.Success(ChapterContent((0 until info.pages).map { api.pageUrl(chapterId, it) }, headers = null, text = null))
                }
            }

            else -> {
                Outcome.Failure(AppError.Source(NO_PAGES))
            }
        }
    }

    private suspend fun report(
        seriesId: String,
        chapters: List<KavitaChapter>,
    ) {
        seen?.finished(
            seriesId,
            chapters.filter { it.finished }.map { FinishedBook(it.id.toString(), instantMillis(it.lastReadingProgressUtc)) },
        )
    }

    private fun bare(
        id: Int,
        title: String,
    ) = SourceManga(
        mangaId = id.toString(),
        title = title,
        image = api.seriesCoverUrl(id.toString()),
        headers = null,
        summary = null,
        tags = emptyList(),
        chapterCount = null,
        completed = false,
        publisher = null,
        status = null,
        contentRating = null,
        medium = null,
        author = null,
        communityRating = null,
        volumesId = null,
    )

    private fun statusWord(raw: Int): String? =
        when (raw) {
            STATUS_ONGOING -> "Ongoing"
            STATUS_HIATUS -> "Hiatus"
            STATUS_COMPLETED, STATUS_ENDED -> "Completed"
            STATUS_CANCELLED -> "Cancelled"
            else -> null
        }

    private fun pageOf(metadata: String?): Int =
        try {
            metadata?.let {
                Json
                    .parseToJsonElement(it)
                    .jsonObject["page"]
                    ?.jsonPrimitive
                    ?.intOrNull
            } ?: 0
        } catch (_: IllegalArgumentException) {
            0
        }

    private fun next(
        page: Int,
        last: Boolean,
    ): String? = if (last) null else buildJsonObject { put("page", page + 1) }.toString()

    internal companion object {
        const val FEED_RECENT = "recent"
        const val FEED_UPDATED = "updated"
        const val FEED_ON_DECK = "ondeck"
        const val FEED_ALL = "all"
        const val LIBRARY_PREFIX = "library:"
        const val PAGE_SIZE = 30
        const val NO_PAGES = "Kavita has no pages for this chapter. Scan the library in Kavita, then try again."
        private const val STATUS_ONGOING = 0
        private const val STATUS_HIATUS = 1
        private const val STATUS_COMPLETED = 2
        private const val STATUS_CANCELLED = 3
        private const val STATUS_ENDED = 4
        private const val ADULT_RATING = 10

        // Kavita numbers a volume of loose chapters -100000 and the volume of specials 100000.
        private const val LOOSE_OR_BELOW = -1000
        private const val SPECIAL_OR_ABOVE = 99_999

        /** Volumes in order, then loose chapters, then specials. */
        fun chaptersOf(volumes: List<KavitaVolume>): List<SourceChapter> {
            val loose =
                volumes.filter {
                    it.number <= LOOSE_OR_BELOW || it.minNumber <= LOOSE_OR_BELOW ||
                        (it.number == 0 && it.minNumber == 0.0)
                }
            val real = volumes.filter { it !in loose && it.minNumber < SPECIAL_OR_ABOVE && it.number < SPECIAL_OR_ABOVE }
            val special = volumes.filter { it.number >= SPECIAL_OR_ABOVE || it.minNumber >= SPECIAL_OR_ABOVE }
            val out = ArrayList<SourceChapter>()
            val specials = ArrayList<SourceChapter>()
            for (volume in real.sortedBy { if (it.minNumber != 0.0) it.minNumber else it.number.toDouble() }) {
                val label = volume.number.toString()
                for (chapter in volume.chapters.sortedBy { numberOf(it) ?: 0.0 }) {
                    if (chapter.isSpecial) {
                        specials += chapterOf(chapter, volumeLabel = null, volumeNumber = null)
                    } else {
                        out +=
                            chapterOf(chapter, label, volume.number)
                    }
                }
            }
            for (volume in loose) {
                for (chapter in volume.chapters.sortedBy { numberOf(it) ?: 0.0 }) {
                    if (chapter.isSpecial) specials += chapterOf(chapter, null, null) else out += chapterOf(chapter, null, null)
                }
            }
            for (volume in special) {
                for (chapter in volume.chapters.sortedBy { it.id }) specials += chapterOf(chapter, null, null)
            }
            return out + specials
        }

        private fun numberOf(chapter: KavitaChapter): Double? =
            if (chapter.isSpecial) {
                null
            } else {
                chapter.minNumber.takeIf { it > 0.0 && it < SPECIAL_OR_ABOVE }
                    ?: chapter.number.toDoubleOrNull()?.takeIf { it > 0.0 && it < SPECIAL_OR_ABOVE }
            }

        private fun chapterOf(
            chapter: KavitaChapter,
            volumeLabel: String?,
            volumeNumber: Int?,
        ): SourceChapter {
            val own = numberOf(chapter)
            val volumeOnly = own == null && !chapter.isSpecial && volumeNumber != null && volumeNumber > 0
            val number = own ?: volumeNumber?.takeIf { volumeOnly }?.toDouble() ?: 0.0
            val name =
                when {
                    chapter.titleName.isNotBlank() -> chapter.titleName
                    chapter.isSpecial -> chapter.title.ifBlank { chapter.range }.ifBlank { "Special" }
                    volumeOnly -> "Volume $volumeNumber"
                    own != null -> "Chapter ${chapter.range.ifBlank { formatNumber(own) }}"
                    else -> chapter.title.ifBlank { "Chapter" }
                }
            return SourceChapter(
                id = chapter.id.toString(),
                name = name,
                number = number,
                timeEpochMillis = instantMillis(chapter.releaseDate) ?: instantMillis(chapter.createdUtc),
                scanlator = null,
                volume = volumeLabel?.takeIf { volumeNumber != null && volumeNumber > 0 },
            )
        }

        private fun formatNumber(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

        private const val FIRST_REAL_YEAR = 1971L
        private const val MILLIS_PER_YEAR = 31_556_952_000L

        /** An instant Kavita wrote, with or without a zone; the empty date it writes for none is null. */
        fun instantMillis(text: String?): Long? {
            val clean = text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val zoned = if (clean.endsWith("Z") || Regex("[+-]\\d\\d:\\d\\d$").containsMatchIn(clean)) clean else "${clean}Z"
            val millis =
                try {
                    Instant.parse(zoned).toEpochMilliseconds()
                } catch (_: IllegalArgumentException) {
                    return null
                }
            return millis.takeIf { it > (FIRST_REAL_YEAR - 1970L) * MILLIS_PER_YEAR }
        }
    }
}
