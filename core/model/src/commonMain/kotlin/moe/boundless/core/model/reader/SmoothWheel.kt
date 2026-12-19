package moe.boundless.core.model.reader

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * The glide of a mouse wheel over a long strip: each notch queues a distance and the strip eases toward it, so a wheel that clicks in
 * steps reads as a smooth scroll. The distance still to go is signed, positive when the content moves up. Pure, so the timing is the
 * same wherever it runs and a test pins it.
 */
public object SmoothWheel {
    /** How far one wheel notch queues, in dp. */
    public const val NOTCH_DP: Double = 96.0

    /** The remaining distance shrinks by a factor of e every this many milliseconds. */
    public const val TIME_CONSTANT_MILLIS: Double = 110.0

    /** The most distance that may wait at once, in dp, so a fast spin does not run on after the reader stops. */
    public const val QUEUE_LIMIT_DP: Double = 3200.0

    /** Below this many pixels the glide is over. */
    private const val SNAP_PX: Double = 0.5

    /** The distance queued after [notches] more notches (positive when the wheel rolled away from the reader, which scrolls up). */
    public fun queue(
        remaining: Double,
        notches: Double,
        notchPx: Double,
        limitPx: Double,
    ): Double = (remaining - notches * notchPx).coerceIn(-limitPx, limitPx)

    /** How far to scroll in a frame of [dtMillis] when [remaining] is still to go: a share of it, and always at least a pixel so the tail ends. */
    public fun step(
        remaining: Double,
        dtMillis: Double,
    ): Double {
        val size = abs(remaining)
        if (size < SNAP_PX) return remaining
        val share = size * (1.0 - exp(-dtMillis.coerceAtLeast(0.0) / TIME_CONSTANT_MILLIS))
        val moved = min(size, if (share < 1.0) 1.0 else share)
        return if (remaining < 0) -moved else moved
    }

    /** Whether the glide has nothing left to do. */
    public fun finished(remaining: Double): Boolean = abs(remaining) < SNAP_PX
}
