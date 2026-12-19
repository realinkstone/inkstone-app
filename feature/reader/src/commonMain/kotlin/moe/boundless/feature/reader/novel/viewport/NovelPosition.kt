package moe.boundless.feature.reader.novel.viewport

import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Where the novel is, as far as the controller needs it: the text on screen and the latest report of the renderer for it. A
 * report names no chapter, so it is kept with the chapter whose text was on screen when it came, and counts only for that one:
 * after a step the old chapter's report is not believed. Before the first report of a chapter, and while pagination is still
 * running, there is none and a step or a key waits for the renderer. Used on the lane only.
 */
internal class NovelPosition(
    private val host: ReaderHost,
) {
    private var last: ReaderEvent.NovelViewport? = null
    private var lastChapterId: String? = null

    /** The novel now on screen, or null while the body is anything else. */
    fun text(): NovelText? = (host.current.body as? ReaderBody.Novel)?.text

    /** The latest report for the chapter on screen, or null before the first of this chapter. */
    fun report(): ReaderEvent.NovelViewport? {
        val chapterId = text()?.chapterId ?: return null
        return last?.takeIf { lastChapterId == chapterId }
    }

    fun observe(
        viewport: ReaderEvent.NovelViewport,
        chapterId: String,
    ) {
        last = viewport
        lastChapterId = chapterId
    }

    /** The layout changed in a way that gives a report new meaning (Scroll to Paged): the next report starts afresh. */
    fun forget() {
        last = null
        lastChapterId = null
    }

    /** Whether the scroll sits at the end of the text: nothing to scroll, or within a point of the extent. */
    fun atEnd(report: ReaderEvent.NovelViewport): Boolean = report.extent <= 0.0 || reachesEnd(report)

    /** Whether the text is longer than its viewport. Text that fits never scrolls and reports only once its layout has settled. */
    fun scrolls(report: ReaderEvent.NovelViewport): Boolean = report.extent > 0.0

    /** Whether the text scrolls and has been scrolled to its end, which is what resting at the end means. */
    fun restedAtEnd(report: ReaderEvent.NovelViewport): Boolean = scrolls(report) && reachesEnd(report)

    private fun reachesEnd(report: ReaderEvent.NovelViewport): Boolean = report.scrollOffset >= report.extent - NovelPageStep.END_SLACK

    /** Puts the viewport at [fraction] of the characters, or on [page] of a paged chapter, once. A landing not yet placed is replaced. */
    fun land(
        fraction: Double?,
        page: Int? = null,
    ) {
        val chapterId = text()?.chapterId ?: return
        val landing = ReaderLanding(host.ids.next(), chapterId, page = page, fraction = fraction)
        host.update { state ->
            val body = state.body as? ReaderBody.Novel ?: return@update state
            state.copy(body = ReaderBody.Novel(body.text.copy(landing = landing)))
        }
    }
}
