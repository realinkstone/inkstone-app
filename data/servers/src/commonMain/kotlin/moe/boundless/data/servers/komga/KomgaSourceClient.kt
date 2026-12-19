package moe.boundless.data.servers.komga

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
import moe.boundless.data.sources.runtime.SourceClient
import kotlin.time.Instant

/** Called with the books of a series each time they are read, so the reading progress the server holds can be brought in. */
internal fun interface BooksSeen {
    suspend fun seen(
        seriesId: String,
        books: List<KomgaBook>,
    )
}

/**
 * The [SourceClient] of one Komga server. No login is ever put into a title, a chapter or a page address: covers and pages are plain
 * addresses on the server, and the loaders add the login at fetch time for that origin (see `ServerAuth`).
 */
internal class KomgaSourceClient(
    override val sourceId: String,
    private val api: KomgaApi,
    private val libraries: List<ServerLibrary>,
    private val seen: BooksSeen? = null,
) : SourceClient {
    override val feeds: List<SourceFeed> =
        listOf(
            SourceFeed(FEED_RECENT, "Latest"),
            SourceFeed(FEED_NEW, "New"),
            SourceFeed(FEED_UPDATED, "Updated"),
            SourceFeed(FEED_ON_DECK, "On Deck"),
            SourceFeed(FEED_ALL, "All Series"),
        ) + libraries.map { SourceFeed(LIBRARY_PREFIX + it.id, "Library: ${it.name}") }

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
        val page = pageOf(query.metadata)
        val text = query.title?.trim().orEmpty()
        val libraryId = query.feed.takeIf { it.startsWith(LIBRARY_PREFIX) }?.removePrefix(LIBRARY_PREFIX)
        if (text.isEmpty() && query.feed == FEED_ON_DECK) return onDeck(page)
        val (path, extra) =
            when {
                text.isNotEmpty() -> "/api/v1/series" to listOf("search" to text, SORT_TITLE)
                libraryId != null -> "/api/v1/series" to listOf("library_id" to libraryId, SORT_TITLE)
                query.feed == FEED_NEW -> "/api/v1/series/new" to emptyList()
                query.feed == FEED_UPDATED -> "/api/v1/series/updated" to emptyList()
                query.feed == FEED_ALL -> "/api/v1/series" to listOf(SORT_TITLE)
                else -> "/api/v1/series/latest" to emptyList()
            }
        val filter = if (text.isNotEmpty() && libraryId != null) extra + ("library_id" to libraryId) else extra
        return when (val answer = api.series(path, page, PAGE_SIZE, filter)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                Outcome.Success(
                    SourceSearchPage(
                        answer.value.content
                            .filterNot {
                                it.deleted
                            }.map(::card),
                        next(page, answer.value.last),
                    ),
                )
            }
        }
    }

    private suspend fun onDeck(page: Int): Outcome<SourceSearchPage> =
        when (val answer = api.onDeck(page, PAGE_SIZE)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                val titles =
                    answer.value.content
                        .distinctBy { it.seriesId }
                        .map { book -> bare(book.seriesId, book.seriesTitle.ifBlank { book.name }) }
                Outcome.Success(SourceSearchPage(titles, next(page, answer.value.last)))
            }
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
        val books =
            when (val answer = api.books(mangaId)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        seen?.seen(mangaId, books)
        val medium = if (books.isNotEmpty() && books.all { profileOf(it) == Profile.Epub }) SourceMedium.Novel else SourceMedium.Comics
        return Outcome.Success(card(series).copy(chapterCount = books.size, medium = medium))
    }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> =
        when (val answer = api.books(mangaId)) {
            is Outcome.Failure -> {
                answer
            }

            is Outcome.Success -> {
                seen?.seen(mangaId, answer.value)
                Outcome.Success(answer.value.map(::chapter))
            }
        }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = Outcome.Success(null)

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        val book =
            when (val answer = api.book(chapterId)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        return when (profileOf(book)) {
            Profile.Epub, Profile.Pdf -> {
                Outcome.Success(
                    ChapterContent(
                        pages = emptyList(),
                        headers = null,
                        text = null,
                        book = BookFile(api.fileUrl(chapterId), headers = null),
                    ),
                )
            }

            Profile.Pages -> {
                pages(book)
            }

            Profile.Unknown -> {
                Outcome.Failure(AppError.Source(UNANALYSED))
            }
        }
    }

    private suspend fun pages(book: KomgaBook): Outcome<ChapterContent> {
        if (book.media.pagesCount <= 0) return Outcome.Failure(AppError.Source(UNANALYSED))
        val list =
            when (val answer = api.pages(book.id)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        if (list.isEmpty()) return Outcome.Failure(AppError.Source(UNANALYSED))
        val urls = list.sortedBy { it.number }.map { api.pageUrl(book.id, it.number, convert = needsConversion(it.mediaType)) }
        return Outcome.Success(ChapterContent(pages = urls, headers = null, text = null))
    }

    private enum class Profile { Pages, Epub, Pdf, Unknown }

    private fun profileOf(book: KomgaBook): Profile {
        val type = book.media.mediaType.lowercase()
        return when {
            book.media.mediaProfile == "EPUB" || type == "application/epub+zip" -> Profile.Epub
            book.media.mediaProfile == "PDF" || type == "application/pdf" -> Profile.Pdf
            book.media.pagesCount > 0 || book.media.mediaProfile == "DIVINA" -> Profile.Pages
            else -> Profile.Unknown
        }
    }

    private fun needsConversion(mediaType: String): Boolean = mediaType.lowercase() !in NATIVE_IMAGES

    private fun card(series: KomgaSeries): SourceManga {
        val meta = series.metadata
        val ended = meta.status == "ENDED"
        return SourceManga(
            mangaId = series.id,
            title = meta.title.ifBlank { series.name },
            image = api.seriesThumbnailUrl(series.id),
            headers = null,
            summary = meta.summary.ifBlank { series.booksMetadata.summary }.ifBlank { null },
            tags = (meta.genres + meta.tags).distinct(),
            chapterCount = series.booksCount.takeIf { it > 0 },
            completed = ended,
            publisher = meta.publisher.ifBlank { null },
            status = statusWord(meta.status),
            contentRating = meta.ageRating?.takeIf { it >= ADULT_AGE }?.let { ContentRating.Mature },
            medium = null,
            author =
                series.booksMetadata.authors
                    .map { it.name }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { null },
            communityRating = null,
            volumesId = null,
        )
    }

    private fun bare(
        id: String,
        title: String,
    ) = SourceManga(
        mangaId = id,
        title = title,
        image = api.seriesThumbnailUrl(id),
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

    private fun chapter(book: KomgaBook): SourceChapter =
        SourceChapter(
            id = book.id,
            name = book.metadata.title.ifBlank { book.name },
            number = if (book.metadata.numberSort != 0.0 || book.number == 0.0) book.metadata.numberSort else book.number,
            timeEpochMillis = releaseMillis(book),
            scanlator = null,
            volume = null,
        )

    private fun releaseMillis(book: KomgaBook): Long? {
        val date = book.metadata.releaseDate?.takeIf { it.isNotBlank() }
        val text = if (date != null) "${date}T00:00:00Z" else book.created
        return try {
            text?.let { Instant.parse(it).toEpochMilliseconds() }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun statusWord(raw: String): String? =
        when (raw) {
            "ENDED" -> "Completed"
            "ONGOING" -> "Ongoing"
            "HIATUS" -> "Hiatus"
            "ABANDONED" -> "Cancelled"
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
        const val FEED_NEW = "new"
        const val FEED_UPDATED = "updated"
        const val FEED_ON_DECK = "ondeck"
        const val FEED_ALL = "all"
        const val LIBRARY_PREFIX = "library:"
        const val PAGE_SIZE = 30
        const val UNANALYSED = "Komga has not analysed this book yet, so it has no pages. Run Analyze on it in Komga, then try again."
        private const val ADULT_AGE = 17
        private val SORT_TITLE = "sort" to "metadata.titleSort,asc"
        private val NATIVE_IMAGES = setOf("image/jpeg", "image/png", "image/gif", "image/webp")
    }
}
