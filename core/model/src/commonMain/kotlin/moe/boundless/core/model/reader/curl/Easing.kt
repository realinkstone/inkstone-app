package moe.boundless.core.model.reader.curl

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** A CSS style cubic bezier easing curve through (0, 0) and (1, 1) with control points (x1, y1) and (x2, y2). */
public class Easing(
    private val x1: Double,
    private val y1: Double,
    private val x2: Double,
    private val y2: Double,
) {
    /** The eased value for [x] from 0 to 1. */
    public fun transform(x: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        var low = 0.0
        var high = 1.0
        var t = x
        repeat(ITERATIONS) {
            t = (low + high) / 2
            val at = bezier(t, x1, x2)
            if (abs(at - x) < TOLERANCE) return bezier(t, y1, y2)
            if (at < x) low = t else high = t
        }
        return bezier(t, y1, y2)
    }

    private fun bezier(
        t: Double,
        c1: Double,
        c2: Double,
    ): Double {
        val u = 1 - t
        return 3 * u * u * t * c1 + 3 * u * t * t * c2 + t * t * t
    }

    public companion object {
        private const val ITERATIONS = 40
        private const val TOLERANCE = 1e-6

        /** Flutter's `Curves.easeIn`. */
        public val EaseIn: Easing = Easing(0.42, 0.0, 1.0, 1.0)

        /** Flutter's `Curves.easeInOutCubic`, the curve of a turn started by a tap or a key. */
        public val EaseInOutCubic: Easing = Easing(0.645, 0.045, 0.355, 1.0)
    }
}

/** A critically damped spring of mass 1 and the given stiffness, in closed form: a platform asks for the value at a time. */
internal class DampedSpring(
    stiffness: Double,
) {
    private val omega: Double = sqrt(stiffness)

    fun at(
        from: Double,
        to: Double,
        velocity: Double,
        seconds: Double,
    ): CurlSpring.State {
        val offset = from - to
        val b = velocity + omega * offset
        val decay = exp(-omega * seconds)
        return CurlSpring.State(to + (offset + b * seconds) * decay, (velocity - omega * (offset + b * seconds) + b) * decay)
    }

    fun duration(
        from: Double,
        to: Double,
        velocity: Double,
    ): Double {
        var t = 0.0
        while (t < LIMIT) {
            val s = at(from, to, velocity, t)
            if (abs(s.position - to) < REST_DISTANCE && abs(s.velocity) < REST_SPEED) return t
            t += STEP
        }
        return LIMIT
    }

    private companion object {
        const val REST_DISTANCE: Double = 0.001
        const val REST_SPEED: Double = 0.01
        const val STEP: Double = 0.004
        const val LIMIT: Double = 3.0
    }
}

/**
 * The spring a released drag settles with: critically damped (mass 1, stiffness 180), so the page runs into place without
 * overshooting. Closed form, so a platform asks for the value at a time instead of integrating.
 */
public object CurlSpring {
    private val spring = DampedSpring(180.0)

    /** Position and speed. */
    public data class State(
        val position: Double,
        val velocity: Double,
    )

    /** Where a spring released at [from] with [velocity] (progress per second) is [seconds] later, heading for [to]. */
    public fun at(
        from: Double,
        to: Double,
        velocity: Double,
        seconds: Double,
    ): State = spring.at(from, to, velocity, seconds)

    /** How long until the spring is at rest, in seconds. */
    public fun duration(
        from: Double,
        to: Double,
        velocity: Double,
    ): Double = spring.duration(from, to, velocity)
}

/**
 * The spring a leaf of a spread settles with: the same critically damped form, softer (stiffness 75), so a page of a book takes about
 * three quarters of a second to land and does not snap shut the way a card does.
 */
public object SpineSpring {
    private val spring = DampedSpring(75.0)

    /** Where a leaf released at [from] with [velocity] (progress per second) is [seconds] later, heading for [to]. */
    public fun at(
        from: Double,
        to: Double,
        velocity: Double,
        seconds: Double,
    ): CurlSpring.State = spring.at(from, to, velocity, seconds)

    /** How long until the leaf is at rest, in seconds. */
    public fun duration(
        from: Double,
        to: Double,
        velocity: Double,
    ): Double = spring.duration(from, to, velocity)
}
