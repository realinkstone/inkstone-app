package moe.boundless.core.model.design

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** A point on the backdrop, in dp or points from the top left. */
public data class AmbientPoint(
    /** Distance from the left edge. */
    public val x: Double,
    /** Distance from the top edge. */
    public val y: Double,
)

/**
 * The ambient field behind glass (`ambient_liquid_backdrop.dart`): four soft accent blobs on the page color, so glass has color
 * to sit on. The apps draw one static frame at [STATIC_TIME]; the clock and the blob paths are kept so a moving field would match.
 */
public object AmbientField {
    /** One blob per brand stop. */
    public const val BLOB_COUNT: Int = 4

    /** The peak alpha of each blob. */
    public const val BLOB_ALPHA: Double = 0.058

    /** The clock the field starts at, and the time of the static frame. */
    public const val STATIC_TIME: Double = 0.2

    /** The clock wraps here. The vertical drift runs at 0.7 of the angle, so only ten turns bring every blob back. */
    public const val CLOCK_WRAP: Double = 10.0

    /** One turn of the horizontal drift, in microseconds (48 s). */
    public const val PERIOD_MICROS: Long = 48_000_000L

    /** The gradient stop positions of a blob, 0 at the center to 1 at the edge. */
    public val stops: List<Double> = listOf(0.0, 0.25, 0.5, 0.75, 1.0)

    /** The falloff at each of [stops], as a share of [BLOB_ALPHA] (`exp(-x^2 / 2 sigma^2)` sampled). */
    public val falloff: List<Double> = listOf(1.0, 0.76, 0.32, 0.08, 0.0)

    private const val RADIUS_SHARE = 0.32
    private const val RADIUS_BASE = 330.0
    private const val CENTER_X = 0.5
    private const val CENTER_Y = 0.55
    private const val DRIFT_X = 0.3
    private const val DRIFT_Y = 0.32
    private const val DRIFT_Y_SPEED = 0.7
    private const val TWO_PI = 2.0 * PI

    /** The radius of each blob on a [width] by [height] canvas: 0.32 of the short side plus 330. */
    public fun radius(
        width: Double,
        height: Double,
    ): Double = min(width, height) * RADIUS_SHARE + RADIUS_BASE

    /** The field clock after [awakeMicros] of use: it starts at [STATIC_TIME] and wraps at [CLOCK_WRAP] where the field repeats. */
    public fun time(awakeMicros: Long): Double = (STATIC_TIME + awakeMicros.toDouble() / PERIOD_MICROS).mod(CLOCK_WRAP)

    /**
     * Where the [count] blobs sit on a [width] by [height] canvas at field time [t], moved by the tilt shift ([shiftX], [shiftY]).
     * They reach low on the screen too, so floating bottom chrome has color behind it.
     */
    public fun centers(
        width: Double,
        height: Double,
        t: Double = STATIC_TIME,
        shiftX: Double = 0.0,
        shiftY: Double = 0.0,
        count: Int = BLOB_COUNT,
    ): List<AmbientPoint> {
        val step = TWO_PI / count
        return List(count) { i ->
            val angle = t * TWO_PI + i * step
            AmbientPoint(
                x = width * CENTER_X + cos(angle) * width * DRIFT_X + shiftX,
                y = height * CENTER_Y + sin(angle * DRIFT_Y_SPEED + i) * height * DRIFT_Y + shiftY,
            )
        }
    }

    /** The radial gradient colors of the blob for brand stop [color], one per [stops] entry. */
    public fun blobColors(color: Int): List<Int> = falloff.map { Argb.withAlpha(color, BLOB_ALPHA * it) }
}
