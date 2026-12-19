package moe.boundless.core.model.design

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A color as hue in degrees (0 up to 360), saturation and lightness (0 to 1) and alpha (0 to 1), the shape of Flutter's
 * `HSLColor`. The accent math clamps lightness and raises saturation here before turning back into [Argb].
 */
public data class Hsl(
    /** Hue in degrees. */
    public val hue: Double,
    /** Saturation, 0 to 1. */
    public val saturation: Double,
    /** Lightness, 0 to 1. */
    public val lightness: Double,
    /** Alpha, 0 to 1. */
    public val alpha: Double = 1.0,
)

/**
 * Color math on `Int` ARGB values (alpha in the top byte), ported from Flutter's `Color`, `HSLColor` and `lib/theme/contrast.dart` so
 * the native apps compute the same tints, inks and contrasts as the Flutter app. Every function rounds a channel to the nearest
 * 8 bit value, as `Color.toARGB32` does. Swift reads these as `Int32`, Compose as `Int`.
 */
public object Argb {
    /** Opaque white. */
    public const val WHITE: Int = 0xFFFFFFFF.toInt()

    /** Opaque black. */
    public const val BLACK: Int = 0xFF000000.toInt()

    /** The WCAG contrast small text needs against its ground. */
    public const val TEXT_CONTRAST: Double = 4.5

    private const val CHANNEL_MAX = 255.0
    private const val LINEAR_THRESHOLD = 0.03928

    /** The alpha byte of [color], 0 to 255. */
    public fun alpha(color: Int): Int = (color ushr 24) and 0xFF

    /** The red byte of [color], 0 to 255. */
    public fun red(color: Int): Int = (color ushr 16) and 0xFF

    /** The green byte of [color], 0 to 255. */
    public fun green(color: Int): Int = (color ushr 8) and 0xFF

    /** The blue byte of [color], 0 to 255. */
    public fun blue(color: Int): Int = color and 0xFF

    /** Packs four bytes (each clamped to 0 to 255) into a color. */
    public fun argb(
        alpha: Int,
        red: Int,
        green: Int,
        blue: Int,
    ): Int = (byte(alpha) shl 24) or (byte(red) shl 16) or (byte(green) shl 8) or byte(blue)

    /** Makes the 24 bit [rgb] value (0xRRGGBB) opaque. */
    public fun opaque(rgb: Int): Int = (rgb and 0x00FFFFFF) or BLACK

    /** [color] with its alpha replaced by [alpha] (0 to 1), as Flutter's `withValues(alpha:)` does. */
    public fun withAlpha(
        color: Int,
        alpha: Double,
    ): Int = (color and 0x00FFFFFF) or (toByte(alpha) shl 24)

    /**
     * Per channel linear interpolation, alpha included, like Flutter's `Color.lerp`. [t] outside 0 to 1 extrapolates and each
     * channel then clamps.
     */
    public fun lerp(
        from: Int,
        to: Int,
        t: Double,
    ): Int =
        argb(
            lerpChannel(alpha(from), alpha(to), t),
            lerpChannel(red(from), red(to), t),
            lerpChannel(green(from), green(to), t),
            lerpChannel(blue(from), blue(to), t),
        )

    /** Relative luminance, 0 (black) to 1 (white), per WCAG, as Flutter's `computeLuminance`. Alpha is ignored. */
    public fun luminance(color: Int): Double =
        0.2126 * linearize(red(color)) + 0.7152 * linearize(green(color)) + 0.0722 * linearize(blue(color))

    /** The WCAG contrast ratio of two colors, 1 to 21, in either order. */
    public fun contrast(
        first: Int,
        second: Int,
    ): Double {
        val a = luminance(first)
        val b = luminance(second)
        return (max(a, b) + 0.05) / (min(a, b) + 0.05)
    }

    /** Whichever of [first] and [second] contrasts more with [ground]; [first] on a tie. */
    public fun moreLegible(
        ground: Int,
        first: Int,
        second: Int,
    ): Int = if (contrast(first, ground) >= contrast(second, ground)) first else second

    /** [foreground] drawn over [background], as Flutter's `Color.alphaBlend`. */
    public fun blend(
        foreground: Int,
        background: Int,
    ): Int {
        val fa = alpha(foreground) / CHANNEL_MAX
        if (fa == 0.0) return background
        val ba = alpha(background) / CHANNEL_MAX
        val inv = 1.0 - fa
        return if (ba == 1.0) {
            argb(
                BYTE_MAX,
                toByte(mix(red(foreground), red(background), fa, inv)),
                toByte(mix(green(foreground), green(background), fa, inv)),
                toByte(mix(blue(foreground), blue(background), fa, inv)),
            )
        } else {
            val backWeight = ba * inv
            val out = fa + backWeight
            argb(
                toByte(out),
                toByte(mix(red(foreground), red(background), fa, backWeight) / out),
                toByte(mix(green(foreground), green(background), fa, backWeight) / out),
                toByte(mix(blue(foreground), blue(background), fa, backWeight) / out),
            )
        }
    }

    /** [color] as hue, saturation and lightness, as `HSLColor.fromColor`. */
    public fun toHsl(color: Int): Hsl {
        val r = red(color) / CHANNEL_MAX
        val g = green(color) / CHANNEL_MAX
        val b = blue(color) / CHANNEL_MAX
        val top = max(r, max(g, b))
        val bottom = min(r, min(g, b))
        val delta = top - bottom
        val lightness = (top + bottom) / 2.0
        val saturation = saturation(delta, lightness)
        return Hsl(hue(r, g, b, top, delta), saturation, lightness, alpha(color) / CHANNEL_MAX)
    }

    /** The color for [hsl], as `HSLColor.toColor`. */
    public fun fromHsl(hsl: Hsl): Int {
        val chroma = (1.0 - abs(2.0 * hsl.lightness - 1.0)) * hsl.saturation
        val secondary = chroma * (1.0 - abs((hsl.hue / 60.0).mod(2.0) - 1.0))
        val match = hsl.lightness - chroma / 2.0
        val (r, g, b) =
            when {
                hsl.hue < 60.0 -> Triple(chroma, secondary, 0.0)
                hsl.hue < 120.0 -> Triple(secondary, chroma, 0.0)
                hsl.hue < 180.0 -> Triple(0.0, chroma, secondary)
                hsl.hue < 240.0 -> Triple(0.0, secondary, chroma)
                hsl.hue < 300.0 -> Triple(secondary, 0.0, chroma)
                else -> Triple(chroma, 0.0, secondary)
            }
        return argb(toByte(hsl.alpha), toByte(r + match), toByte(g + match), toByte(b + match))
    }

    /**
     * [color] pulled toward [toward] in tenths until it reads at [ratio] against [background], or [toward] when no tenth does.
     * The step is judged on the rounded color, so the result really reaches [ratio] (Flutter judges the unrounded one).
     */
    public fun liftToContrast(
        color: Int,
        toward: Int,
        background: Int,
        ratio: Double,
    ): Int {
        for (i in 0..LIFT_STEPS) {
            val candidate = lerp(color, toward, i / LIFT_STEPS.toDouble())
            if (contrast(candidate, background) >= ratio) return candidate
        }
        return toward
    }

    /**
     * [color] moved toward white or black, whichever reaches [ratio] against [background] with the smaller change, and the better
     * of the two when neither does. For an accent that can be light or dark over a tinted surface.
     */
    public fun liftToContrastEither(
        color: Int,
        background: Int,
        ratio: Double,
    ): Int {
        if (contrast(color, background) >= ratio) return color
        val toWhite = liftToContrast(color, WHITE, background, ratio)
        val toBlack = liftToContrast(color, BLACK, background, ratio)
        val whiteOk = contrast(toWhite, background) >= ratio
        val blackOk = contrast(toBlack, background) >= ratio
        return when {
            whiteOk && !blackOk -> toWhite

            blackOk && !whiteOk -> toBlack

            // Both work: the one closer to where the color already is.
            whiteOk && blackOk -> if (distance(toWhite, color) <= distance(toBlack, color)) toWhite else toBlack

            else -> if (contrast(toWhite, background) >= contrast(toBlack, background)) toWhite else toBlack
        }
    }

    private const val LIFT_STEPS = 10
    private const val BYTE_MAX = 255

    private fun distance(
        a: Int,
        b: Int,
    ): Double = abs(luminance(a) - luminance(b))

    private fun byte(value: Int): Int = value.coerceIn(0, BYTE_MAX)

    private fun toByte(unit: Double): Int = (unit * CHANNEL_MAX).roundToInt().coerceIn(0, BYTE_MAX)

    private fun mix(
        a: Int,
        b: Int,
        weightA: Double,
        weightB: Double,
    ): Double = weightA * (a / CHANNEL_MAX) + weightB * (b / CHANNEL_MAX)

    private fun lerpChannel(
        a: Int,
        b: Int,
        t: Double,
    ): Int = toByte(((a / CHANNEL_MAX) * (1.0 - t) + (b / CHANNEL_MAX) * t).coerceIn(0.0, 1.0))

    private fun linearize(channel: Int): Double {
        val c = channel / CHANNEL_MAX
        return if (c <= LINEAR_THRESHOLD) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    // Pure black is 0 over 0, and Flutter's clampDouble turns that NaN into the maximum, so black reads as fully saturated.
    private fun saturation(
        delta: Double,
        lightness: Double,
    ): Double {
        if (lightness == 1.0) return 0.0
        val raw = delta / (1.0 - abs(2.0 * lightness - 1.0))
        return if (raw.isNaN()) 1.0 else raw.coerceIn(0.0, 1.0)
    }

    private fun hue(
        r: Double,
        g: Double,
        b: Double,
        top: Double,
        delta: Double,
    ): Double {
        val degrees =
            when {
                top == 0.0 -> 0.0
                top == r -> 60.0 * ((g - b) / delta).mod(6.0)
                top == g -> 60.0 * ((b - r) / delta + 2.0)
                else -> 60.0 * ((r - g) / delta + 4.0)
            }
        return if (degrees.isNaN()) 0.0 else degrees
    }
}
