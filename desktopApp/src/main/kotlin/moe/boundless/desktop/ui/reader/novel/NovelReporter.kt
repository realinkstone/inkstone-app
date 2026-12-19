package moe.boundless.desktop.ui.reader.novel

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport

/**
 * Decides when a measured viewport goes to the holder, by the shared rule: a change of place, page or extent goes at once, a change of
 * the scroll offset alone waits for the interval, and the last offset goes when the scroll comes to rest.
 */
internal class NovelReporter(
    private val send: (ReaderEvent.NovelViewport) -> Unit,
) {
    private var last: ReaderEvent.NovelViewport? = null
    private var lastAt = 0L

    /** Sends [next] when it is due. False means it is not due yet and should be offered again once the scroll is at rest. */
    fun offer(
        next: ReaderEvent.NovelViewport,
        settled: Boolean,
    ): Boolean {
        val now = System.nanoTime() / NANOS_PER_MILLI
        val since = if (last == null) Long.MAX_VALUE else now - lastAt
        if (!ViewportReport.novelDue(last, next, since, settled)) return false
        last = next
        lastAt = now
        send(next)
        return true
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
