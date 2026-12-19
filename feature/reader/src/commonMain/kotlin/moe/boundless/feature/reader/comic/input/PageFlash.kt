package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.EinkRefresh
import moe.boundless.core.model.reader.FlashCounter
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The page flash of the e-ink refresh and of Flash On Page Change (ported from `_flashPage` and `_turnPage`): a `Flash` command on
 * every Nth page change, counted by the shared [FlashCounter]. E-ink mode counts every page change the renderer reports, a swipe
 * and a jump included. Without it only a turn the reader asked for (a tap, a key, an auto turn) counts, and a swipe does not.
 *
 * The flash waits for the report of the new cell and is not sent with the turn, because the state holds one command and a flash
 * sent beside `TurnPage` would replace it. A flash that finds another command still waiting is skipped, never that command.
 * Used on the lane only.
 */
internal class PageFlash(
    private val host: ReaderHost,
) {
    private val counter = FlashCounter()
    private var askedAt: Long? = null

    /** The controller put a `TurnPage` in the state: the cell change that follows counts as a turn even without e-ink. */
    fun turnAsked() {
        askedAt = host.now()
    }

    /** A chapter opened: the cadence starts over. */
    fun reset() {
        counter.reset()
        askedAt = null
    }

    /** The renderer reported a different cell of the same chapter. */
    fun cellChanged() {
        val settings = host.current.comicSettings
        val eink = settings.einkActive(host.services.device.supportsEink)
        val asked = askedAt?.let { host.now() - it <= ASK_WINDOW_MILLIS } == true
        askedAt = null
        if (!eink && !asked) return
        val enabled = EinkRefresh.flashEnabled(settings.flashOnPageChange, eink)
        if (counter.turn(enabled, settings.flashEveryPages) && host.current.command == null) host.command(ReaderCommand.Flash)
    }

    private companion object {
        /** A turn that was asked for and was dropped (a zoomed page, a finger down) must not make the next swipe flash. */
        const val ASK_WINDOW_MILLIS = 2_000L
    }
}
