package moe.boundless.desktop.ui.reader.comic

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport

/**
 * Decides when a measured viewport crosses into the holder. The rule is the shared [ViewportReport.comicDue]: the first report of a
 * chapter, and any change of the chapter, page, cell, extent or whether the last page decoded, go at once; a change of the offset
 * alone waits for the interval, and the last offset is never dropped because a trailing report goes out when the scroll comes to
 * rest or, if the finger holds still, when the interval has passed. A chapter that never scrolls is heard from when it lays out and
 * when its last page decodes, which the renderer offers here after every layout pass and every decode.
 *
 * [postDelayed] runs a single delayed task on the main thread; the reporter arms at most one at a time.
 */
internal class ViewportReporter(
    private val nowMillis: () -> Long,
    private val postDelayed: (delayMillis: Long, action: () -> Unit) -> Unit,
    private val send: (ReaderEvent.ComicViewport) -> Unit,
) {
    private var last: ReaderEvent.ComicViewport? = null
    private var lastAt = 0L
    private var pending: ReaderEvent.ComicViewport? = null
    private var armed = false

    /** Offers [next], measured now. [settled] is true when the scroll has come to rest. */
    fun offer(
        next: ReaderEvent.ComicViewport,
        settled: Boolean = false,
    ) {
        val now = nowMillis()
        val since = if (last == null) Long.MAX_VALUE else now - lastAt
        when {
            ViewportReport.comicDue(last, next, since, settled) -> emit(next, now)
            ViewportReport.comicChanged(last, next) -> hold(next, since)
            else -> pending = null
        }
    }

    /** Forgets what was sent, so the next report counts as the first of its chapter. */
    fun reset() {
        last = null
        pending = null
    }

    /** The last report that went out, for the renderer's own checks. */
    val lastSent: ReaderEvent.ComicViewport? get() = last

    private fun emit(
        next: ReaderEvent.ComicViewport,
        now: Long,
    ) {
        last = next
        lastAt = now
        pending = null
        send(next)
    }

    // The offset moved alone and not enough time has passed: keep the newest and make sure one delayed task will send it.
    private fun hold(
        next: ReaderEvent.ComicViewport,
        since: Long,
    ) {
        pending = next
        if (armed) return
        armed = true
        val wait = (ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS - since).coerceAtLeast(1L)
        postDelayed(wait) {
            armed = false
            pending?.let { offer(it, settled = true) }
        }
    }
}
