package moe.boundless.desktop.ui.reader.comic

import kotlin.math.min

/**
 * The pixels one frame of auto scroll moves. A frame's share is rarely a whole pixel at 120 Hz, so the remainder is carried to the
 * next frame instead of being dropped, which would make the strip slower than its speed on a fast display. A frame that took more
 * than 100 ms (the app was paused) counts as 100, so the strip does not jump when it comes back.
 */
internal class AutoScrollPacer {
    private var carry = 0.0

    /** The whole pixels to scroll for [frameNanos] at [pointsPerSecond] on a screen of [density] pixels per point. */
    fun step(
        frameNanos: Long,
        pointsPerSecond: Double,
        density: Float,
    ): Int {
        val seconds = min(frameNanos, MAX_FRAME_NANOS).coerceAtLeast(0L) / NANOS_PER_SECOND
        val exact = pointsPerSecond * density * seconds + carry
        val whole = exact.toInt()
        carry = exact - whole
        return whole
    }

    /** Forgets the remainder, when scrolling starts again after a pause. */
    fun reset() {
        carry = 0.0
    }

    /** When auto scroll runs. */
    companion object {
        private const val MAX_FRAME_NANOS = 100_000_000L
        private const val NANOS_PER_SECOND = 1_000_000_000.0

        /** It runs while it is playing, no finger is on the pages and, if the setting asks, the controls are hidden. */
        fun runs(
            playing: Boolean,
            touching: Boolean,
            chromeVisible: Boolean,
            pauseWithChrome: Boolean,
        ): Boolean = playing && !touching && !(pauseWithChrome && chromeVisible)
    }
}
