package moe.boundless.data.servers.opds

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.servers.ServerLibrary
import moe.boundless.data.sources.runtime.SourceClient

/**
 * The [SourceClient] of one OPDS catalog (read only). Each section of the catalog's first page is a feed; an entry that holds a book
 * is a title with one chapter per format it can be opened in, and an entry that leads to another page (a series, an author) is a title
 * whose chapters are the books on that page. No login is ever put into a title, a chapter or an address: pictures and files are plain
 * addresses, and the loaders add the login at fetch time for that origin (see `ServerAuth`).
 */
internal class OpdsSourceClient(
    override val sourceId: String,
    private val baseUrl: String,
    private val api: OpdsApi,
    private val sections: List<ServerLibrary>,
) : SourceClient {
    private var template: String? = null

    override val feeds: List<SourceFeed> =
        if (sections.isEmpty()) {
            listOf(SourceFeed(FEED_RECENT, "Catalog"))
        } else {
            sections.mapIndexed { index, section -> SourceFeed(if (index == 0) FEED_RECENT else FEED_PREFIX + section.id, section.name) }
        }

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
        val text = query.title?.trim().orEmpty()
        val cursor = query.metadata
        val url =
            when {
                cursor != null -> cursorOf(cursor)
                text.isNotEmpty() -> searchAddress(text)
                else -> Outcome.Success(feedAddress(query.feed))
            }
        val address =
            when (url) {
                is Outcome.Failure -> return url
                is Outcome.Success -> url.value
            }
        val feed =
            when (val answer = api.feed(address)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        val cards = feed.entries.mapNotNull { entry -> OpdsRef.of(entry)?.let { card(it) } }
        return Outcome.Success(SourceSearchPage(cards, feed.next?.let { buildJsonObject { put("next", it) }.toString() }))
    }

    private fun feedAddress(feed: String): String =
        when {
            feed.startsWith(FEED_PREFIX) -> feed.removePrefix(FEED_PREFIX)
            feed == FEED_RECENT -> sections.firstOrNull()?.id ?: baseUrl
            else -> sections.firstOrNull()?.id ?: baseUrl
        }

    private fun cursorOf(metadata: String): Outcome<String> =
        try {
            Outcome.Success(
                Json
                    .parseToJsonElement(metadata)
                    .jsonObject
                    .getValue("next")
                    .jsonPrimitive.content,
            )
        } catch (_: NoSuchElementException) {
            Outcome.Failure(AppError.Parse("The catalog page could not be continued."))
        } catch (_: IllegalArgumentException) {
            Outcome.Failure(AppError.Parse("The catalog page could not be continued."))
        }

    private suspend fun searchAddress(text: String): Outcome<String> {
        if (template == null) {
            val link =
                when (val root = api.root()) {
                    is Outcome.Failure -> return root
                    is Outcome.Success -> root.value.search
                } ?: return Outcome.Failure(AppError.Source(NO_SEARCH))
            template =
                when (val answer = api.searchTemplate(link)) {
                    is Outcome.Failure -> return answer
                    is Outcome.Success -> answer.value
                } ?: return Outcome.Failure(AppError.Source(NO_SEARCH))
        }
        return Outcome.Success(OpdsParser.expand(template.orEmpty(), text))
    }

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = Outcome.Success(emptyList())

    override suspend fun details(mangaId: String): Outcome<SourceManga> {
        val ref = OpdsRef.decode(mangaId) ?: return Outcome.Failure(AppError.NotFound(UNKNOWN_TITLE))
        if (ref.isBook) {
            return Outcome.Success(card(ref).copy(chapterCount = bookChapters(ref).size, medium = mediumOf(ref)))
        }
        val books =
            when (val answer = sectionBooks(ref)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        return Outcome.Success(card(ref).copy(chapterCount = books.size, medium = books.firstOrNull()?.let { mediumOf(it) }))
    }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> {
        val ref = OpdsRef.decode(mangaId) ?: return Outcome.Failure(AppError.NotFound(UNKNOWN_TITLE))
        if (ref.isBook) return Outcome.Success(bookChapters(ref))
        return when (val answer = sectionBooks(ref)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                Outcome.Success(
                    answer.value.mapIndexed { index, book ->
                        SourceChapter(book.encode(), book.t, (index + 1).toDouble(), null, null, null)
                    },
                )
            }
        }
    }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = Outcome.Success(null)

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        val asked = OpdsFormat.byKey(chapterId)
        val book = (if (asked != null) OpdsRef.decode(mangaId) else OpdsRef.decode(chapterId))?.takeIf { it.isBook }
        if (book == null) return Outcome.Failure(AppError.NotFound(UNKNOWN_TITLE))
        val groups = formatsOf(book)
        val format =
            asked?.takeIf { it in groups }
                ?: groups.keys.firstOrNull { it.readable }
                ?: groups.keys.firstOrNull()
                ?: return Outcome.Failure(AppError.Source(NOTHING_TO_READ))
        if (!format.readable) {
            val what = if (format == OpdsFormat.Other) "this kind of file" else "${format.label} files"
            return Outcome.Failure(AppError.Source("The reader cannot open $what yet, so this book cannot be read here."))
        }
        val link = groups.getValue(format).first()
        return if (format == OpdsFormat.Stream) {
            streamed(link)
        } else {
            Outcome.Success(ChapterContent(emptyList(), headers = null, text = null, book = BookFile(link.href, null)))
        }
    }

    private fun streamed(link: OpdsLink): Outcome<ChapterContent> {
        val count = link.count ?: 0
        if (count <= 0 ||
            "{pageNumber}" !in link.href
        ) {
            return Outcome.Failure(AppError.Source("This catalog does not say how many pages the book has."))
        }
        val pages = (0 until count).map { link.href.replace("{pageNumber}", it.toString()).replace("{maxWidth}", MAX_WIDTH) }
        return Outcome.Success(ChapterContent(pages, headers = null, text = null))
    }

    // The links of a book by format, readable formats first in the order the reader prefers.
    private fun formatsOf(ref: OpdsRef): Map<OpdsFormat, List<OpdsLink>> =
        ref.l
            .map { it.link() }
            .groupBy { OpdsFormat.of(it) }
            .toList()
            .sortedBy { it.first.ordinal }
            .toMap()

    private fun bookChapters(ref: OpdsRef): List<SourceChapter> {
        val groups = formatsOf(ref)
        val shown = groups.keys.filter { it.readable }.ifEmpty { groups.keys.take(1) }
        return shown.mapIndexed { index, format ->
            val name = if (shown.size == 1) ref.t else "${ref.t} (${format.label})"
            SourceChapter(format.key, name, (index + 1).toDouble(), null, null, null)
        }
    }

    // The format the reader would open first decides: text for a book, pictures for the rest.
    private fun mediumOf(ref: OpdsRef): SourceMedium =
        when (formatsOf(ref).keys.firstOrNull { it.readable }) {
            OpdsFormat.Epub, OpdsFormat.Mobi -> SourceMedium.Novel
            else -> SourceMedium.Comics
        }

    // The books on a section's pages. A section made only of sections (a series of volumes) is followed one level.
    private suspend fun sectionBooks(ref: OpdsRef): Outcome<List<OpdsRef>> {
        val start = ref.h ?: return Outcome.Failure(AppError.NotFound(UNKNOWN_TITLE))
        val books = ArrayList<OpdsRef>()
        val subsections = ArrayList<OpdsRef>()
        var address: String? = start
        var pages = 0
        while (address != null && pages < MAX_PAGES && books.size < MAX_BOOKS) {
            val feed =
                when (val answer = api.feed(address)) {
                    is Outcome.Failure -> return if (pages == 0) answer else Outcome.Success(books)
                    is Outcome.Success -> answer.value
                }
            for (entry in feed.entries) {
                val child = OpdsRef.of(entry) ?: continue
                if (child.isBook) books += child else subsections += child
            }
            address = feed.next
            pages++
        }
        if (books.isEmpty()) {
            for (child in subsections.take(MAX_SUBSECTIONS)) {
                val feed = (api.feed(child.h ?: continue) as? Outcome.Success)?.value ?: continue
                feed.entries
                    .mapNotNull { OpdsRef.of(it) }
                    .filter { it.isBook }
                    .forEach { books += it }
                if (books.size >= MAX_BOOKS) break
            }
        }
        return Outcome.Success(books)
    }

    private fun card(ref: OpdsRef) =
        SourceManga(
            mangaId = ref.encode(),
            title = ref.t,
            image = ref.c ?: ref.i,
            headers = null,
            summary = ref.s,
            tags = emptyList(),
            chapterCount = null,
            completed = false,
            publisher = null,
            status = null,
            contentRating = null,
            medium = null,
            author = ref.a,
            communityRating = null,
            volumesId = null,
        )

    internal companion object {
        const val FEED_RECENT = "recent"
        const val FEED_PREFIX = "feed:"
        const val UNKNOWN_TITLE = "This title is not in the catalog any more."
        const val NO_SEARCH = "This catalog does not offer search."
        const val NOTHING_TO_READ = "This book has nothing the reader can open."
        private const val MAX_PAGES = 6
        private const val MAX_BOOKS = 400
        private const val MAX_SUBSECTIONS = 24
        private const val MAX_WIDTH = "2000"
    }
}
