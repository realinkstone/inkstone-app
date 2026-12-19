package moe.boundless.kmp.player.logic

import kotlin.math.abs

/** Which third of the picture a tap fell in. */
internal enum class TapZone {
    Left,
    Center,
    Right,
    ;

    companion object {
        fun of(
            x: Float,
            width: Float,
        ): TapZone {
            if (width <= 0f) return Center
            val third = width / 3f
            return when {
                x < third -> Left
                x > third * 2f -> Right
                else -> Center
            }
        }
    }
}

/** Reading a drag as the swipe up that opens the episode list. */
internal object EpisodeSwipe {
    private const val MIN_RISE = 70f
    private const val STEEPNESS = 1.6f
    private const val LOWER_PART_START = 0.4f

    /** The swipe starts in the lower part of the picture and goes mostly up. All numbers are in the same unit (pixels). */
    fun isOpen(
        startY: Float,
        height: Float,
        dx: Float,
        dy: Float,
        minRise: Float = MIN_RISE,
    ): Boolean {
        val up = -dy
        return up > minRise && up > abs(dx) * STEEPNESS && startY > height * LOWER_PART_START
    }
}

/** Reading a pinch as fit or fill. */
internal object PinchFill {
    private const val GROW = 1.08f
    private const val SHRINK = 0.92f

    /** The fill state after a pinch that ended at [scale], from [current]: spread to fill, pinch together to fit. */
    fun next(
        current: Boolean,
        scale: Float,
    ): Boolean =
        when {
            scale > GROW && !current -> true
            scale < SHRINK && current -> false
            else -> current
        }
}

/** The seek ripple of a double tap: repeated taps on one side add up. */
internal data class SeekFlash(
    val forward: Boolean,
    val seconds: Int,
    val stamp: Long,
) {
    companion object {
        const val STEP_SECONDS = 10

        fun next(
            previous: SeekFlash?,
            forward: Boolean,
            stamp: Long,
        ): SeekFlash = SeekFlash(forward, (if (previous?.forward == forward) previous.seconds else 0) + STEP_SECONDS, stamp)
    }
}
