package moe.boundless.feature.reader.novel.viewport

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.rules.ViewportProgress
import moe.boundless.feature.reader.rules.ViewportReport
import moe.boundless.feature.reader.session.ReaderHost

/**
 * What a report of the novel viewport becomes: the progress the dock draws and the history stores, and the movement the session
 * hears. The renderer reports geometry and a place; the share is derived here with `ViewportProgress.novel`, the share of the
 * characters before the first visible line, and 1 for text that fits one screen or one page, so two platforms cannot write two
 * numbers for one place. The holder publishes only when a field a view draws changed. A report is also sent when the extent
 * changes and once the layout of a chapter has settled, also when it fits and never scrolls, and it is enough for the lookahead
 * to start: the session asks the next chapter once the share or the page says so (`shouldPrefetchNovel`). Used on the lane only.
 */
internal class NovelViewportReports(
    private val host: ReaderHost,
    private val position: NovelPosition,
    private val flash: NovelPageFlash,
    private val autoScroll: NovelAutoScroll,
    private val edges: NovelEdges,
) {
    suspend fun handle(viewport: ReaderEvent.NovelViewport) {
        val text = position.text() ?: return
        val chapter = host.current.chapter ?: return
        // A report from the text the reader just left, which can be longer than this one, names a paragraph that is not here.
        if (viewport.paragraph !in text.paragraphs.indices) return
        val before = position.report()
        if (before != null && !ViewportReport.novelChanged(before, viewport)) return
        position.observe(viewport, text.chapterId)
        edges.observed(viewport)
        flash.observe(before, viewport)
        val progress = progressOf(viewport)
        if (host.current.progress != progress) host.update { it.copy(progress = progress) }
        // The state carries the page count before the session judges the lookahead from it.
        host.progress.moved(chapter.id, progress.fraction, progress.page.takeIf { it >= 0 }, progress.pageCount.takeIf { it > 0 })
        if (autoScroll.reachedEnd(viewport)) edges.autoScrolled()
    }

    private fun progressOf(viewport: ReaderEvent.NovelViewport): ReaderProgress {
        val paged = viewport.pageCount > 0
        return ReaderProgress(
            fraction = ViewportProgress.novel(viewport),
            page = if (paged) viewport.page.coerceIn(0, viewport.pageCount - 1) else -1,
            pageCount = if (paged) viewport.pageCount else 0,
            cellCount = 0,
        )
    }
}
