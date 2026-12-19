package moe.boundless.desktop.ui.reader

import kotlin.math.abs

/**
 * Page turns from the wheel. A notch turns a page. A touch pad swipe turns at most one: it goes on sending small amounts, with its
 * momentum, long after the fingers lift, so after a turn (or a pan) nothing more happens until it has been quiet for a moment.
 */
internal class WheelPager(
    private val preciseStep: Float = PRECISE_STEP,
) {
    private var sum = 0f
    private var lastEvent = 0L
    private var lastStep = 0L
    private var spent = false

    /** The swipe under way is used up: the page panned with it. */
    fun spend(now: Long) {
        spent = true
        lastEvent = now
        sum = 0f
    }

    /** Takes [notches] at [now] in milliseconds: 1 turns forward, -1 back, 0 does nothing yet. */
    fun feed(
        notches: Float,
        precise: Boolean,
        now: Long,
    ): Int {
        val gap = now - lastEvent
        lastEvent = now
        if (precise) {
            if (spent && gap < QUIET_MILLIS) return 0
            spent = false
        } else if (now - lastStep < COOLDOWN_MILLIS) {
            return 0
        }
        if (gap > STALE_MILLIS || sum * notches < 0f) sum = 0f
        sum += notches
        if (abs(sum) < (if (precise) preciseStep else 1f)) return 0
        val step = if (sum > 0f) 1 else -1
        sum = 0f
        lastStep = now
        spent = precise
        return step
    }

    companion object {
        const val PRECISE_STEP = 2.5f
        private const val COOLDOWN_MILLIS = 160L
        private const val QUIET_MILLIS = 120L
        private const val STALE_MILLIS = 400L
    }
}
