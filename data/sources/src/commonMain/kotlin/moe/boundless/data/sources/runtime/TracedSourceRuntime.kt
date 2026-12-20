package moe.boundless.data.sources.runtime

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.tracing.traced

/**
 * Puts every source call on the trace timeline, so Perfetto and Instruments show how long a search or a chapter list took
 * in the source and not only in the screen. [clientFor] is wrapped in a [TraceNames.SOURCE_LOAD] span, which covers the
 * engine load on a source's first use. The client it returns traces each call; it is a new wrapper per call of [clientFor]
 * over the same inner client.
 */
internal class TracedSourceRuntime(
    private val inner: SourceRuntime,
    private val tracer: Tracer,
) : SourceRuntime {
    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> =
        when (val outcome = tracer.traced(TraceNames.SOURCE_LOAD) { inner.clientFor(sourceId) }) {
            is Outcome.Success -> Outcome.Success(TracedSourceClient(outcome.value, tracer))
            is Outcome.Failure -> outcome
        }

    override fun isLoaded(sourceId: String): Boolean = inner.isLoaded(sourceId)

    override suspend fun invalidate(sourceId: String) = inner.invalidate(sourceId)

    override suspend fun trimMemory() = inner.trimMemory()
}

/**
 * A client whose calls each run inside a span named for the method. `similarTo` is not traced: no screen of the catalog
 * slice calls it and [TraceNames] has no name for it. The span ends however the call ends, a failed [Outcome], a thrown
 * error or a cancellation included.
 */
internal class TracedSourceClient(
    private val inner: SourceClient,
    private val tracer: Tracer,
) : SourceClient by inner {
    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> =
        tracer.traced(TraceNames.SOURCE_SEARCH) { inner.search(query) }

    override suspend fun searchTags(): Outcome<List<SearchTag>> = tracer.traced(TraceNames.SOURCE_SEARCH_TAGS) { inner.searchTags() }

    override suspend fun sortOptions(): Outcome<List<SortOption>> = inner.sortOptions()

    override suspend fun details(mangaId: String): Outcome<SourceManga> =
        tracer.traced(TraceNames.SOURCE_DETAILS) { inner.details(mangaId) }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> =
        tracer.traced(TraceNames.SOURCE_CHAPTERS) {
            inner.chapters(mangaId)
        }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> =
        tracer.traced(TraceNames.SOURCE_CHAPTER_DATES) {
            inner.chapterDates(mangaId)
        }

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> = tracer.traced(TraceNames.SOURCE_PAGES) { inner.chapterPages(mangaId, chapterId, bypassCache) }
}
