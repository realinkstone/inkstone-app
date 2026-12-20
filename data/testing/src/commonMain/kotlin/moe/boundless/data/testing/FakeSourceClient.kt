package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.runtime.SourceClient

/**
 * A [SourceClient] a test scripts. Every call is recorded and answered by a handler the test replaces, so a screen's
 * paging, failures and slow answers are driven without a script engine. The defaults are an empty source.
 */
public class FakeSourceClient(
    override val sourceId: String = "fake",
    override val feeds: List<SourceFeed> = emptyList(),
) : SourceClient {
    /** Every query the screen sent, in order. */
    public val searches: MutableList<SourceSearchQuery> = mutableListOf()

    /** Answers each search. Replace it to script paging, failures and slow answers. */
    public var searchHandler: suspend (SourceSearchQuery) -> Outcome<SourceSearchPage> =
        { Outcome.Success(SourceSearchPage(emptyList(), null)) }

    /** What the filter call answers. */
    public var tagsResult: Outcome<List<SearchTag>> = Outcome.Success(emptyList())

    /** How many times the filter was asked for. */
    public var tagCalls: Int = 0
        private set

    /** The title ids whose details were asked for, in order. */
    public val detailsCalls: MutableList<String> = mutableListOf()

    /** Answers each details call. */
    public var detailsHandler: suspend (String) -> Outcome<SourceManga> =
        { Outcome.Failure(AppError.NotFound("No such title.")) }

    /** The title ids whose chapters were asked for, in order. */
    public val chaptersCalls: MutableList<String> = mutableListOf()

    /** Answers each chapters call. */
    public var chaptersHandler: suspend (String) -> Outcome<List<SourceChapter>> = { Outcome.Success(emptyList()) }

    /** The details and chapters this device kept from an earlier answer; null means none. */
    public var keptDetails: SourceManga? = null
    public var keptChapters: List<SourceChapter>? = null

    override suspend fun cachedDetails(mangaId: String): SourceManga? = keptDetails

    override suspend fun cachedChapters(mangaId: String): List<SourceChapter>? = keptChapters

    /** The answers of the release date calls, one per call. Empty means the source sends none. */
    public var dateBatches: MutableList<Outcome<ChapterDates?>> = mutableListOf()

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> {
        searches += query
        return searchHandler(query)
    }

    override suspend fun searchTags(): Outcome<List<SearchTag>> {
        tagCalls += 1
        return tagsResult
    }

    /** What the sort call answers. */
    public var sortResult: Outcome<List<SortOption>> = Outcome.Success(emptyList())

    override suspend fun sortOptions(): Outcome<List<SortOption>> = sortResult

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = Outcome.Success(emptyList())

    override suspend fun details(mangaId: String): Outcome<SourceManga> {
        detailsCalls += mangaId
        return detailsHandler(mangaId)
    }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> {
        chaptersCalls += mangaId
        return chaptersHandler(mangaId)
    }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> =
        if (dateBatches.isEmpty()) Outcome.Success(null) else dateBatches.removeAt(0)

    /** The `mangaId/chapterId` of every pages call, in order. */
    public val pagesCalls: MutableList<String> = mutableListOf()

    /** Answers each pages call with the title id, the chapter id and whether the cache was bypassed. Empty chapters by default. */
    public var pagesHandler: suspend (String, String, Boolean) -> Outcome<ChapterContent> =
        { _, _, _ -> Outcome.Success(ChapterContent(pages = emptyList(), headers = null, text = null)) }

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        pagesCalls += "$mangaId/$chapterId"
        return pagesHandler(mangaId, chapterId, bypassCache)
    }

    /**
     * Serves [pages] in order: the first query gets the first page and a cursor, each cursor handed back gets the next page,
     * and the last page has no cursor. The cursor is `{"p":N}`, a JSON object as a real source sends.
     */
    public fun servePages(pages: List<List<SourceManga>>) {
        searchHandler = { query ->
            val index = query.metadata?.let { cursorIndex(it) } ?: 0
            val results = pages.getOrElse(index) { emptyList() }
            val next = if (index + 1 < pages.size) """{"p":${index + 1}}""" else null
            Outcome.Success(SourceSearchPage(results, next))
        }
    }

    private fun cursorIndex(metadata: String): Int =
        metadata
            .substringAfter("\"p\":")
            .substringBefore('}')
            .trim()
            .toIntOrNull() ?: 0
}
