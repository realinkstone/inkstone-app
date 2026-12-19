package moe.boundless.data.sources.runtime

import moe.boundless.core.model.ChapterRef

/**
 * Where a reader tells a source's own backend how far it got in a chapter, as the page the reader is on. A server (Komga) keeps it so
 * another app of the reader's can continue. Only the position goes here: a finished chapter reaches the backend through the read marks.
 * The sink throttles and retries on its own, and never throws but cancellation.
 */
public interface SourceProgressSink {
    /** The reader is at [fraction] (0 to 1) of [chapter]; [page] counts from 1 of [pageCount] pages when it is a comic. */
    public suspend fun progress(
        chapter: ChapterRef,
        fraction: Double,
        page: Int?,
        pageCount: Int?,
    )

    /** The sink of a graph with no servers. */
    public companion object None : SourceProgressSink {
        override suspend fun progress(
            chapter: ChapterRef,
            fraction: Double,
            page: Int?,
            pageCount: Int?,
        ) {}
    }
}
