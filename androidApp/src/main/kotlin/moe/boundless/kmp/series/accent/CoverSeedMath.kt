package moe.boundless.kmp.series.accent

import moe.boundless.core.model.design.Argb
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The seed color of a cover (`decodeAndAverageCoverColor` in the Flutter `cover_palette_extractor.dart`): every pixel counts a
 * little and a saturated one counts several times more, so a pale cover with one bold splash still gives a visible tint and not
 * a gray average of its background. Pure, on pixels the platform decoded at [DECODE_WIDTH_PX].
 */
internal object CoverSeedMath {
    /** The width the cover is decoded at. A single color needs nowhere near the native size. */
    const val DECODE_WIDTH_PX = 32

    /** What every pixel weighs before its saturation is added, so a gray cover never has a zero total. */
    const val BASE_WEIGHT = 0.15

    private const val CHANNEL_MAX = 255

    /** The opaque seed of [pixels] (ARGB ints, alpha ignored), or null when there are none. */
    fun average(pixels: IntArray): Int? {
        if (pixels.isEmpty()) return null
        var red = 0.0
        var green = 0.0
        var blue = 0.0
        var total = 0.0
        for (pixel in pixels) {
            val r = Argb.red(pixel).toDouble()
            val g = Argb.green(pixel).toDouble()
            val b = Argb.blue(pixel).toDouble()
            val weight = BASE_WEIGHT + saturation(r, g, b)
            red += r * weight
            green += g * weight
            blue += b * weight
            total += weight
        }
        if (total <= 0.0) return null
        return Argb.argb(CHANNEL_MAX, channel(red / total), channel(green / total), channel(blue / total))
    }

    /** The HSV saturation of a color, 0 for black. */
    fun saturation(
        r: Double,
        g: Double,
        b: Double,
    ): Double {
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        return if (high <= 0.0) 0.0 else (high - low) / high
    }

    private fun channel(value: Double): Int = value.roundToInt().coerceIn(0, CHANNEL_MAX)
}
