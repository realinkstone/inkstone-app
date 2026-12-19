package moe.boundless.core.model.design

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArgbTest {
    private fun solid(rgb: Int): Int = (0xFF shl 24) or rgb

    @Test
    fun `channels pack and unpack`() {
        val color = Argb.argb(0x12, 0x34, 0x56, 0x78)
        assertEquals(0x12345678, color)
        assertEquals(0x12, Argb.alpha(color))
        assertEquals(0x34, Argb.red(color))
        assertEquals(0x56, Argb.green(color))
        assertEquals(0x78, Argb.blue(color))
    }

    @Test
    fun `packing clamps each channel to a byte`() {
        assertEquals(solid(0xFF0000), Argb.argb(300, 999, -5, 0))
    }

    @Test
    fun `opaque sets the alpha byte`() {
        assertEquals(solid(0x4B3AED), Argb.opaque(0x4B3AED))
        assertEquals(solid(0x4B3AED), Argb.opaque(0x004B3AED))
    }

    @Test
    fun `withAlpha rounds to the nearest byte like Flutter`() {
        assertEquals(0x17FFFFFF, Argb.withAlpha(Argb.WHITE, 0.09))
        assertEquals(0x29FFFFFF, Argb.withAlpha(Argb.WHITE, 0.16))
        assertEquals(0x21241D57, Argb.withAlpha(solid(0x241D57), 0.13))
        assertEquals(0x38241D57, Argb.withAlpha(solid(0x241D57), 0.22))
        assertEquals(0x80FFFFFF.toInt(), Argb.withAlpha(Argb.WHITE, 0.5))
    }

    @Test
    fun `withAlpha clamps and replaces the old alpha`() {
        assertEquals(Argb.WHITE, Argb.withAlpha(0x10FFFFFF, 2.0))
        assertEquals(0x00FFFFFF, Argb.withAlpha(Argb.WHITE, -1.0))
        assertEquals(0x80102030.toInt(), Argb.withAlpha(0x10102030, 0.5))
    }

    @Test
    fun `lerp hits both ends`() {
        val a = solid(0x4B3AED)
        val b = solid(0x17AACB)
        assertEquals(a, Argb.lerp(a, b, 0.0))
        assertEquals(b, Argb.lerp(a, b, 1.0))
    }

    @Test
    fun `lerp goes per channel and rounds`() {
        assertEquals(solid(0x808080), Argb.lerp(Argb.BLACK, Argb.WHITE, 0.5))
        // 75 * 0.55 = 41.25, 58 * 0.55 = 31.9, 237 * 0.55 = 130.35
        assertEquals(solid(0x292082), Argb.lerp(Argb.BLACK, solid(0x4B3AED), 0.55))
    }

    @Test
    fun `lerp moves the alpha too`() {
        assertEquals(0x80FFFFFF.toInt(), Argb.lerp(0x00FFFFFF, Argb.WHITE, 0.5))
    }

    @Test
    fun `lerp clamps when it extrapolates`() {
        assertEquals(Argb.WHITE, Argb.lerp(Argb.BLACK, Argb.WHITE, 2.0))
        assertEquals(Argb.BLACK, Argb.lerp(Argb.BLACK, Argb.WHITE, -1.0))
    }

    @Test
    fun `luminance spans zero to one`() {
        assertEquals(0.0, Argb.luminance(Argb.BLACK), 1e-12)
        assertEquals(1.0, Argb.luminance(Argb.WHITE), 1e-12)
    }

    @Test
    fun `luminance follows the WCAG curve`() {
        // 0x80 = 0.50196, linear ((0.50196 + 0.055) / 1.055)^2.4 = 0.2159
        assertEquals(0.2159, Argb.luminance(solid(0x808080)), 1e-4)
        assertEquals(0.2126, Argb.luminance(solid(0xFF0000)), 1e-12)
        assertEquals(0.7152, Argb.luminance(solid(0x00FF00)), 1e-12)
        assertEquals(0.0722, Argb.luminance(solid(0x0000FF)), 1e-12)
    }

    @Test
    fun `luminance uses the linear segment of a dark channel`() {
        // 5 / 255 is under 0.03928, so it is divided by 12.92.
        assertEquals(0.2126 * (5 / 255.0 / 12.92), Argb.luminance(solid(0x050000)), 1e-12)
    }

    @Test
    fun `contrast of black on white is twenty one in either order`() {
        assertEquals(21.0, Argb.contrast(Argb.BLACK, Argb.WHITE), 1e-9)
        assertEquals(21.0, Argb.contrast(Argb.WHITE, Argb.BLACK), 1e-9)
        assertEquals(1.0, Argb.contrast(solid(0x4B3AED), solid(0x4B3AED)), 1e-12)
    }

    @Test
    fun `the Default tint on the Dark page is 2 point 9`() {
        assertEquals(2.93, Argb.contrast(solid(0x4B3AED), solid(0x0A0B11)), 0.01)
    }

    @Test
    fun `moreLegible picks the better ink and the first on a tie`() {
        assertEquals(Argb.BLACK, Argb.moreLegible(Argb.WHITE, Argb.WHITE, Argb.BLACK))
        assertEquals(Argb.WHITE, Argb.moreLegible(Argb.BLACK, Argb.WHITE, Argb.BLACK))
        assertEquals(Argb.WHITE, Argb.moreLegible(solid(0x808080), Argb.WHITE, Argb.WHITE))
    }

    @Test
    fun `an opaque color blends to itself`() {
        assertEquals(solid(0x4B3AED), Argb.blend(solid(0x4B3AED), solid(0x0A0B11)))
    }

    @Test
    fun `a transparent color blends to the background`() {
        assertEquals(solid(0x0A0B11), Argb.blend(0x004B3AED, solid(0x0A0B11)))
    }

    @Test
    fun `half black over white blends to a mid gray`() {
        // alpha 128 of 255 weighs white 127 of 255.
        assertEquals(solid(0x7F7F7F), Argb.blend(Argb.withAlpha(Argb.BLACK, 0.5), Argb.WHITE))
    }

    @Test
    fun `blending onto a translucent background keeps the combined alpha`() {
        assertEquals(0x80FF0000.toInt(), Argb.blend(0x80FF0000.toInt(), 0x00000000))
    }

    @Test
    fun `primaries have the textbook hue saturation and lightness`() {
        assertHsl(Argb.toHsl(solid(0xFF0000)), 0.0, 1.0, 0.5)
        assertHsl(Argb.toHsl(solid(0x00FF00)), 120.0, 1.0, 0.5)
        assertHsl(Argb.toHsl(solid(0x0000FF)), 240.0, 1.0, 0.5)
        assertHsl(Argb.toHsl(solid(0xFFFF00)), 60.0, 1.0, 0.5)
        assertHsl(Argb.toHsl(solid(0x00FFFF)), 180.0, 1.0, 0.5)
        assertHsl(Argb.toHsl(solid(0xFF00FF)), 300.0, 1.0, 0.5)
    }

    @Test
    fun `a gray has no saturation and white is fully light`() {
        assertHsl(Argb.toHsl(solid(0x808080)), 0.0, 0.0, 0x80 / 255.0)
        assertHsl(Argb.toHsl(Argb.WHITE), 0.0, 0.0, 1.0)
    }

    @Test
    fun `pure black reads as saturated like Flutter`() {
        // Zero over zero is NaN and Flutter's clampDouble turns NaN into the maximum.
        assertHsl(Argb.toHsl(Argb.BLACK), 0.0, 1.0, 0.0)
    }

    @Test
    fun `hue stays under 360 for a magenta red`() {
        val hsl = Argb.toHsl(solid(0xFF0010))
        assertTrue(hsl.hue > 340.0 && hsl.hue < 360.0, "hue ${hsl.hue}")
    }

    @Test
    fun `the alpha rides through the HSL form`() {
        val hsl = Argb.toHsl(0x80FF0000.toInt())
        assertEquals(128 / 255.0, hsl.alpha, 1e-12)
        assertEquals(0x80FF0000.toInt(), Argb.fromHsl(hsl))
    }

    @Test
    fun `HSL back to color rebuilds the primaries`() {
        assertEquals(solid(0xFF0000), Argb.fromHsl(Hsl(0.0, 1.0, 0.5)))
        assertEquals(solid(0x00FF00), Argb.fromHsl(Hsl(120.0, 1.0, 0.5)))
        assertEquals(solid(0x0000FF), Argb.fromHsl(Hsl(240.0, 1.0, 0.5)))
        assertEquals(solid(0x808080), Argb.fromHsl(Hsl(0.0, 0.0, 0.5)))
    }

    @Test
    fun `colors survive a round trip through HSL`() {
        val samples =
            AccentPalettes.all.flatMap { it.brand + it.accent + it.tint } +
                listOf(solid(0x336699), solid(0xC9A0A0), solid(0x8C8C8C), solid(0x010102), solid(0xFEFEFE))
        for (color in samples) {
            assertEquals(color, Argb.fromHsl(Argb.toHsl(color)), "0x${color.toUInt().toString(16)}")
        }
    }

    private fun assertHsl(
        hsl: Hsl,
        hue: Double,
        saturation: Double,
        lightness: Double,
    ) {
        assertTrue(abs(hsl.hue - hue) < 1e-9, "hue ${hsl.hue} vs $hue")
        assertTrue(abs(hsl.saturation - saturation) < 1e-9, "saturation ${hsl.saturation} vs $saturation")
        assertTrue(abs(hsl.lightness - lightness) < 1e-9, "lightness ${hsl.lightness} vs $lightness")
    }
}
