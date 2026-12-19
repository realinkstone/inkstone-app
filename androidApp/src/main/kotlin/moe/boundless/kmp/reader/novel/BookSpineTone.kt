package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.SpineWidth
import kotlin.math.max
import kotlin.math.min

/**
 * The gutter's colours, all drawn from the page colour (ported from `BookSpineTone`). A light page gets a shadow in a darker shade of
 * itself; a page too dark to shade gets a lift. Colours are ARGB integers with full alpha; the strengths are separate.
 */
internal data class BookSpineTone(
    val shade: Int,
    val shadeAlpha: Double,
    val lift: Int,
    val liftAlpha: Double,
    /** How much a dark page needs a lit slope beside the crease: 1 on black, none from the mid tones up. */
    val relief: Double,
) {
    /** Whether the gutter is shaded rather than lifted. */
    val shaded: Boolean get() = shadeAlpha >= liftAlpha

    /** The tone and the crease geometry. */
    companion object {
        private const val SHADE_LIGHTNESS = 0.12
        private const val SHADE_SATURATION = 1.1
        private const val LIFT_TOWARD_WHITE = 0.85
        private const val FULL_ALPHA = 0xFF000000.toInt()
        private const val CHANNEL_MASK = 0xFF
        private const val BYTE = 255.0

        /** The tone for a page painted [pageArgb]. */
        fun of(pageArgb: Int): BookSpineTone {
            val r = channel(pageArgb, 16)
            val g = channel(pageArgb, 8)
            val b = channel(pageArgb, 0)
            val v = 0.2126 * r + 0.7152 * g + 0.0722 * b
            val cap = smooth(0.015, 0.1, v)
            val hsl = Hsl.of(r, g, b)
            val shade = hsl.copy(l = hsl.l * SHADE_LIGHTNESS, s = min(1.0, hsl.s * SHADE_SATURATION)).toArgb()
            return BookSpineTone(
                shade = shade,
                shadeAlpha = lerp(0.94, 0.34, smooth(0.1, 0.95, v)) * cap,
                lift = mix(pageArgb, 0xFFFFFF, LIFT_TOWARD_WHITE),
                liftAlpha = (1 - cap) * 0.22,
                relief = 1 - smooth(0.1, 0.3, v),
            )
        }

        /** How far the crease reaches from the centre, as a share of the gutter. */
        fun reach(width: SpineWidth): Double =
            when (width) {
                SpineWidth.Narrow -> 0.22
                SpineWidth.Medium -> 0.33
                SpineWidth.Wide -> 0.44
            }

        /** The gutter in use for a spread [spreadWidth] wide: 8 percent of it from 24 to 140 when none is given. */
        fun gutterOf(
            spreadWidth: Double,
            gutter: Double?,
        ): Double = max(0.0, gutter ?: (spreadWidth * 0.08).coerceIn(24.0, 140.0))

        /** The crease's half width, never past the text edge or 72 dp. */
        fun halfExtent(
            gutter: Double,
            width: SpineWidth,
        ): Double = min(gutter * reach(width), 72.0)

        private fun channel(
            argb: Int,
            shift: Int,
        ): Double = ((argb ushr shift) and CHANNEL_MASK) / BYTE

        private fun smooth(
            a: Double,
            b: Double,
            x: Double,
        ): Double {
            val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
            return t * t * (3 - 2 * t)
        }

        private fun lerp(
            a: Double,
            b: Double,
            t: Double,
        ): Double = a + (b - a) * t

        private fun mix(
            from: Int,
            toRgb: Int,
            t: Double,
        ): Int {
            fun part(shift: Int): Int {
                val a = (from ushr shift) and CHANNEL_MASK
                val b = (toRgb ushr shift) and CHANNEL_MASK
                return Math.round(lerp(a.toDouble(), b.toDouble(), t)).toInt().coerceIn(0, CHANNEL_MASK)
            }
            return FULL_ALPHA or (part(16) shl 16) or (part(8) shl 8) or part(0)
        }
    }
}

/** A colour as hue in degrees, saturation and lightness, the model the shade is derived in. */
internal data class Hsl(
    val h: Double,
    val s: Double,
    val l: Double,
) {
    /** The colour as opaque ARGB. */
    fun toArgb(): Int {
        val c = (1 - kotlin.math.abs(2 * l - 1)) * s
        val x = c * (1 - kotlin.math.abs((h / 60.0) % 2 - 1))
        val m = l - c / 2
        val (r, g, b) =
            when {
                h < 60 -> Triple(c, x, 0.0)
                h < 120 -> Triple(x, c, 0.0)
                h < 180 -> Triple(0.0, c, x)
                h < 240 -> Triple(0.0, x, c)
                h < 300 -> Triple(x, 0.0, c)
                else -> Triple(c, 0.0, x)
            }

        fun byte(v: Double): Int = Math.round((v + m) * 255).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }

    /** Conversions from RGB. */
    companion object {
        /** The HSL of a colour whose channels are 0 to 1. */
        fun of(
            r: Double,
            g: Double,
            b: Double,
        ): Hsl {
            val high = max(r, max(g, b))
            val low = min(r, min(g, b))
            val delta = high - low
            val l = (high + low) / 2
            if (delta == 0.0) return Hsl(0.0, 0.0, l)
            val s = delta / (1 - kotlin.math.abs(2 * l - 1))
            val hue =
                when (high) {
                    r -> ((g - b) / delta) % 6
                    g -> (b - r) / delta + 2
                    else -> (r - g) / delta + 4
                } * 60
            return Hsl(if (hue < 0) hue + 360 else hue, s.coerceIn(0.0, 1.0), l)
        }
    }
}
