package moe.boundless.feature.reader.novel.viewport

import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.StepCause

/**
 * How the reader moves through a novel: the page a tap, a key or the menu asks for, the scrubber, the jump to a page and the
 * first and last place of the chapter. A step is a command for the renderer (turn a page, scroll most of a viewport) or a chapter
 * step; a scrub or a jump is a landing, a place in the chapter the renderer puts the viewport at. Used on the lane only.
 */
internal class NovelMoves(
    private val host: ReaderHost,
    private val position: NovelPosition,
) {
    /**
     * One page forward or back, crossing the end of the chapter where the text ends (see [NovelPageStep]). The renderer must have
     * reported the chapter: before that nothing is known of where it is, and a held key must not cascade through chapters whose
     * text never showed. [cause] decides where a chapter entered backwards lands: the Flutter tap zones and keys share this step
     * and back into the end of the chapter before.
     */
    suspend fun advance(
        forward: Boolean,
        cause: StepCause = StepCause.Key,
    ) {
        val report = position.report() ?: return
        val hasPrevious = host.current.chapter?.hasPrevious == true
        val move =
            if (host.current.novelSettings.readingMode.isPaged) {
                NovelPageStep.paged(forward, report.page, report.pageCount, hasPrevious)
            } else {
                NovelPageStep.scrolled(forward, report.scrollOffset, report.extent, hasPrevious)
            }
        when (move) {
            NovelMove.Turn -> host.command(ReaderCommand.TurnPage(forward, auto = false))
            NovelMove.Scroll -> host.command(ReaderCommand.ScrollViewport(forward, NovelPageStep.VIEWPORT_SHARE))
            NovelMove.Chapter -> host.steps.step(forward, cause)
            NovelMove.Nothing -> Unit
        }
    }

    /** The next or the previous chapter by a cell of the grid or a chord, and nothing past either end of the list. */
    suspend fun chapter(forward: Boolean) {
        val chapter = host.current.chapter ?: return
        if (if (forward) !chapter.hasNext else !chapter.hasPrevious) return
        host.steps.step(forward, StepCause.Button)
    }

    /** The scrubber: a share of the chapter's characters. A paged novel lands on the page that holds the place. */
    fun scrub(fraction: Double) {
        if (fraction.isNaN()) return
        host.chrome.activity()
        position.land(fraction.coerceIn(0.0, 1.0))
    }

    /** A page picked from the grid or the dialog, which a paged novel shows. A scrolling one has no pages to pick from. */
    fun jump(page: Int) {
        if (host.current.sheet is ReaderSheet.JumpToPage) host.update { it.copy(sheet = null) }
        if (!host.current.novelSettings.readingMode.isPaged) return
        val count = position.report()?.pageCount ?: return
        if (count > 0) position.land(fraction = null, page = page.coerceIn(0, count - 1))
    }

    /** Home and End: the top or the end of the chapter. */
    fun edge(end: Boolean) {
        host.chrome.activity()
        position.land(if (end) 1.0 else 0.0)
    }

    /** A short step in a scrolling novel (Mac Up and Down). A paged novel has no line to move by. */
    fun line(forward: Boolean) {
        if (host.current.novelSettings.readingMode.isPaged || position.text() == null) return
        host.command(ReaderCommand.ScrollLine(forward))
    }
}
