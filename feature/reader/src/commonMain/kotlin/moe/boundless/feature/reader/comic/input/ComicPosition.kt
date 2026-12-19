package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Where the comic is, as far as the input needs it: the chapter in view, its page and its cell, and how many cells it has. The
 * renderer reports it with `ComicViewport`, which the input sees on its way to the flow, so a step never waits for the flow to have
 * written the progress. Before the first report of a chapter the dock's progress and the landing stand in. Used on the lane only.
 */
internal class ComicPosition(
    private val host: ReaderHost,
) {
    /** The latest report, or null before the first of this reader. */
    var last: ReaderEvent.ComicViewport? = null
        private set

    fun observe(viewport: ReaderEvent.ComicViewport) {
        last = viewport
    }

    fun reset() {
        last = null
    }

    /** The comic now on screen, or null while the body is anything else. */
    fun book(): ComicBook? = (host.current.body as? ReaderBody.Comic)?.book

    /**
     * The chapter in view: the one the last report named while it is still in the book (a stitched strip has several), else the
     * chapter of the dock. After a step the old chapter is gone from the book, so a stale report is not believed.
     */
    fun chapterId(): String? {
        val seen = last?.chapterId
        if (seen != null && book()?.chapters?.any { it.chapterId == seen } == true) return seen
        return host.current.chapter?.id
    }

    /** The number of pages of [chapterId] in the book, 0 when it is not there. */
    fun pageCount(chapterId: String): Int =
        book()
            ?.chapters
            ?.firstOrNull { it.chapterId == chapterId }
            ?.pages
            ?.size ?: 0

    /** The cells of the chapter in view: the last report, else what the dock holds, else its pages (a cell is a page). */
    fun cellCount(): Int {
        val reported = report()?.cellCount ?: 0
        if (reported > 0) return reported
        val shown = host.current.progress.cellCount
        if (shown > 0) return shown
        return chapterId()?.let(::pageCount) ?: 0
    }

    /** The cell in view from 0: the last report, else the one the dock's share stands for, else the landing, else the first. */
    fun cell(): Int {
        val reported = report()
        if (reported != null && reported.cellCount > 0) return reported.cell
        val progress = host.current.progress
        if (progress.cellCount > 0) return PagedProgress.cellOf(progress.fraction, progress.cellCount)
        return landingPage() ?: 0
    }

    /** The page in view from 0, for the page actions of a tap that did not name one. */
    fun page(): Int =
        report()?.page ?: host.current.progress.page
            .takeIf { it >= 0 } ?: landingPage() ?: 0

    // The report counts only for the chapter it is about.
    private fun report(): ReaderEvent.ComicViewport? = last?.takeIf { it.chapterId == chapterId() }

    private fun landingPage(): Int? =
        book()
            ?.landing
            ?.takeIf { it.chapterId == chapterId() }
            ?.page
}
