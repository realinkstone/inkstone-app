package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.reader.ReaderLabels
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.rules.ViewportProgress
import moe.boundless.feature.reader.session.ReaderHost

/**
 * From a viewport report to the progress a view draws and the position the history stores. The progress is derived here from
 * geometry (`ViewportProgress.comic`), so a paged position is `cell / (cells - 1)` on every platform, and it reaches the state
 * only when a view would draw something else, because a strip reports about twenty times a second while it moves. The session
 * hears every report: it decides what to write and when, and its lookahead starts from here. Used on the lane only.
 */
internal class ProgressFeed(
    private val host: ReaderHost,
) {
    /** Takes [viewport], a report of [chapter], into the state and to the session. */
    suspend fun report(
        viewport: ReaderEvent.ComicViewport,
        chapter: ComicChapter,
    ) {
        val next = ViewportProgress.comic(viewport, chapter.pages.size)
        // The state first: the session's lookahead reads the cell count of the dock to judge a chapter of one cell.
        if (drawnDiffers(host.current.progress, next)) host.update { it.copy(progress = next) }
        host.progress.moved(
            viewport.chapterId,
            next.fraction,
            viewport.page.takeIf { viewport.cellCount > 0 },
            next.pageCount.takeIf {
                it >
                    0
            },
            chapterRange = viewport.chapterExtent >= 0.0,
        )
    }

    // A paged position is exact, a strip is drawn as a whole percent, so a sub percent step is not worth a new state.
    private fun drawnDiffers(
        shown: ReaderProgress,
        next: ReaderProgress,
    ): Boolean {
        if (shown.page != next.page || shown.pageCount != next.pageCount || shown.cellCount != next.cellCount ||
            shown.pageSpan != next.pageSpan
        ) {
            return true
        }
        if (next.cellCount > 0) return shown.fraction != next.fraction
        return ReaderLabels.percent(shown.fraction) != ReaderLabels.percent(next.fraction)
    }
}
