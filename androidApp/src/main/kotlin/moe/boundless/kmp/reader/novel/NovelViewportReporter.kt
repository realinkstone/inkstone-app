package moe.boundless.kmp.reader.novel

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport

/**
 * Decides when a measured novel viewport crosses into the holder. The rule is the shared [ViewportReport.novelDue]: the first report
 * of a chapter, and any change of the place, the page or its count, or the extent, go at once; a change of the scroll offset alone
 * waits for the interval, and the last offset is never dropped because a trailing report goes out when the scroll comes to rest or,
 * if the finger holds still, when the interval has passed. A text that fits one screen or one page never scrolls, so its first
 * report, which the renderer offers once its layout has settled, and the one after a layout that changes the extent are all the holder
 * hears, and it reads progress 1 from them.
 *
 * [postDelayed] runs a single delayed task on the main thread; the reporter arms at most one at a time.
 */
internal class NovelViewportReporter(
    private val nowMillis: () -> Long,
    private val postDelayed: (delayMillis: Long, action: () -> Unit) -> Unit,
    private val send: (ReaderEvent.NovelViewport) -> Unit,
) {
    private var last: ReaderEvent.NovelViewport? = null
    private var lastAt = 0L
    private var pending: ReaderEvent.NovelViewport? = null
    private var armed = false

    /** Offers [next], measured now. [settled] is true when the scroll has come to rest. */
    fun offer(
        next: ReaderEvent.NovelViewport,
        settled: Boolean = false,
    ) {
        val now = nowMillis()
        val since = if (last == null) Long.MAX_VALUE else now - lastAt
        when {
            ViewportReport.novelDue(last, next, since, settled) -> emit(next, now)
            ViewportReport.novelChanged(last, next) -> hold(next, since)
            else -> pending = null
        }
    }

    /** Forgets what was sent, so the next report counts as the first of its chapter. */
    fun reset() {
        last = null
        pending = null
    }

    /** The last report that went out, for the renderer's own checks. */
    val lastSent: ReaderEvent.NovelViewport? get() = last

    private fun emit(
        next: ReaderEvent.NovelViewport,
        now: Long,
    ) {
        last = next
        lastAt = now
        pending = null
        send(next)
    }

    // The offset moved alone and not enough time has passed: keep the newest and make sure one delayed task will send it.
    private fun hold(
        next: ReaderEvent.NovelViewport,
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
