package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.FlashCounter
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The page flash of the e-ink refresh and of Flash On Page Change in a paged novel (ported from `PageFlashDriver` and its use in
 * `_onPageScroll`): a `Flash` command on every Nth settled page change, counted by the shared [FlashCounter]. Every page change
 * the renderer reports counts, a swipe and a jump included, as the Flutter novel reader counts them. A scrolling novel never
 * flashes. The first report of a chapter and a report whose page count differs (a reflow moved the page) only set the baseline,
 * and a new chapter starts the count over. A flash that finds another command still waiting is skipped, never that command.
 * Used on the lane only.
 */
internal class NovelPageFlash(
    private val host: ReaderHost,
) {
    private val counter = FlashCounter()

    /** [before] is the report this one follows in the same chapter, or null for the first of a chapter. */
    fun observe(
        before: ReaderEvent.NovelViewport?,
        next: ReaderEvent.NovelViewport,
    ) {
        if (before == null) {
            counter.reset()
            return
        }
        if (next.pageCount <= 0 || before.pageCount != next.pageCount || before.page == next.page) return
        val settings = host.current.novelSettings
        val eink = EinkRefresh.active(settings.einkMode, host.services.device.supportsEink)
        val enabled = EinkRefresh.flashEnabled(settings.flashOnPageChange, eink)
        if (counter.turn(enabled, settings.flashEveryPages) && host.current.command == null) host.command(ReaderCommand.Flash)
    }

    /** The reader is opening: the count starts over. */
    fun reset() = counter.reset()
}
