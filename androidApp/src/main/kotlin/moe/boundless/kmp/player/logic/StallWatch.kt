package moe.boundless.kmp.player.logic

import kotlin.math.abs

/**
 * Counts the seconds a picture that should be moving has not moved. It does not look at the network: a stream that arrives and never
 * plays is as stuck as one that does not arrive, and a player that stays in its waiting state with nothing to say is only seen this way.
 */
internal class StallWatch {
    private var stuck = 0.0
    private var last = Double.NaN

    /**
     * One beat of [seconds]. [waiting] is whether the player should be moving and is not. A move of the [position], or a beat that is
     * not waiting, starts the count again. True once, each time [limit] seconds have passed without a move; the count then starts again.
     */
    fun beat(
        waiting: Boolean,
        position: Double,
        seconds: Double,
        limit: Double,
    ): Boolean {
        val moved = last.isNaN() || abs(position - last) > MOVED
        last = position
        if (!waiting || moved) {
            stuck = 0.0
            return false
        }
        stuck += seconds
        if (stuck < limit) return false
        stuck = 0.0
        return true
    }

    /** A new stream starts with a clean count. */
    fun reset() {
        stuck = 0.0
        last = Double.NaN
    }

    private companion object {
        const val MOVED = 0.05
    }
}
