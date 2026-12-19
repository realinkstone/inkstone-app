package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause

/**
 * How the reader moves through the pages of a comic: the step a tap, a key or the menu asks for, the scrubber and the jump to a
 * page. Every move is a command for the renderer or a chapter step. A paged step is one `TurnPage` while a cell lies that way (the
 * renderer pans a page taller than its cell first, see [PagedPan]), and off the first or last cell it is the chapter's. Used on the
 * lane only.
 */
internal class PageMoves(
    private val host: ReaderHost,
    private val position: ComicPosition,
    private val flash: PageFlash,
    private val autoPlay: AutoPlay,
) {
    // A command is for a renderer, and a renderer exists only while the comic is on screen; one left in the state would be performed
    // by the next renderer that appears.
    fun command(command: ReaderCommand) {
        if (position.book() != null) host.command(command)
    }

    /** One page forward or back: a strip scrolls a viewport, a paged comic turns a cell or, off its edge, steps the chapter. */
    suspend fun advance(
        forward: Boolean,
        cause: StepCause,
    ) {
        if (host.current.comicSettings.readingMode.isLongStrip) {
            command(ReaderCommand.ScrollViewport(forward, ONE_VIEWPORT))
            return
        }
        when (PagedStep.decide(forward, position.cell(), position.cellCount())) {
            PagedMove.Turn -> turn(forward, auto = false)
            PagedMove.Chapter -> host.steps.step(forward, cause)
        }
    }

    /** Turns one page. An auto turn is the timer's and the renderer may drop it; a turn by the reader starts that wait again. */
    fun turn(
        forward: Boolean,
        auto: Boolean,
    ) {
        if (position.book() == null) return
        flash.turnAsked()
        if (!auto) autoPlay.restartWait()
        host.command(ReaderCommand.TurnPage(forward, auto))
    }

    /**
     * The scrubber: the share of the chapter. A paged comic inverts the share the flow wrote with the same rule, so the thumb lands
     * on the page it came from; a strip scrolls to the share.
     */
    fun scrub(fraction: Double) {
        val chapterId = position.chapterId()
        if (chapterId == null || fraction.isNaN()) return
        host.chrome.activity()
        if (host.current.comicSettings.readingMode.isLongStrip) {
            command(ReaderCommand.ScrollToFraction(chapterId, fraction.coerceIn(0.0, 1.0)))
        } else {
            val cells = position.cellCount()
            if (cells > 0) command(ReaderCommand.ShowPage(chapterId, PagedProgress.cellOf(fraction, cells)))
        }
    }

    /** The page the jump dialog or grid picked. The dialog is the sheets' work and closes here once it has answered. */
    fun jump(page: Int) {
        val chapterId = position.chapterId()
        val count = chapterId?.let(position::pageCount) ?: 0
        if (chapterId != null && count > 0) command(ReaderCommand.ShowPage(chapterId, page.coerceIn(0, count - 1)))
        if (host.current.sheet is ReaderSheet.JumpToPage) host.update { it.copy(sheet = null) }
    }

    /** Home and End: the first or the last page of the chapter in view. */
    fun edgePage(last: Boolean) {
        val chapterId = position.chapterId() ?: return
        val count = position.pageCount(chapterId)
        if (count > 0) command(ReaderCommand.ShowPage(chapterId, if (last) count - 1 else 0))
    }

    private companion object {
        const val ONE_VIEWPORT = 1.0
    }
}
