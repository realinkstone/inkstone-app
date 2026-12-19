package moe.boundless.kmp.series.accent

import moe.boundless.core.model.design.Argb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The seed of a cover, from `decodeAndAverageCoverColor` in the Flutter `cover_palette_extractor.dart`. */
class CoverSeedMathTest {
    private fun px(
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
    ): Int = Argb.argb(a, r, g, b)

    @Test
    fun `a cover with no pixels has no seed`() {
        assertNull(CoverSeedMath.average(IntArray(0)))
    }

    @Test
    fun `one pixel is its own seed and comes out opaque`() {
        assertEquals(px(40, 120, 200), CoverSeedMath.average(intArrayOf(px(40, 120, 200))))
        assertEquals(px(40, 120, 200), CoverSeedMath.average(intArrayOf(px(40, 120, 200, a = 10))))
    }

    @Test
    fun `a gray cover averages plainly because every pixel weighs the same`() {
        assertEquals(px(128, 128, 128), CoverSeedMath.average(intArrayOf(px(0, 0, 0), px(255, 255, 255))))
    }

    @Test
    fun `a black cover does not divide by zero`() {
        assertEquals(px(0, 0, 0), CoverSeedMath.average(IntArray(8) { px(0, 0, 0) }))
    }

    @Test
    fun `a saturated pixel counts several times more than a gray one`() {
        // Red weighs 1.15 and the gray 0.15: red (255 * 1.15 + 128 * 0.15) / 1.3 is 240, the others 15.
        assertEquals(px(240, 15, 15), CoverSeedMath.average(intArrayOf(px(255, 0, 0), px(128, 128, 128))))
    }

    @Test
    fun `a pale cover with one bold splash still gives a visible tint`() {
        val pixels = IntArray(31) { px(235, 235, 235) } + px(220, 20, 40)
        val seed = CoverSeedMath.average(pixels)!!
        // The plain average would keep red at 235 and green at 227.
        assertEquals(true, Argb.green(seed) < 215 && Argb.green(seed) < Argb.red(seed) - 10)
    }

    @Test
    fun `saturation is zero for black and gray and one for a pure color`() {
        assertEquals(0.0, CoverSeedMath.saturation(0.0, 0.0, 0.0))
        assertEquals(0.0, CoverSeedMath.saturation(90.0, 90.0, 90.0))
        assertEquals(1.0, CoverSeedMath.saturation(255.0, 0.0, 0.0))
        assertEquals(0.5, CoverSeedMath.saturation(200.0, 100.0, 100.0))
    }

    @Test
    fun `the cover is decoded 32 pixels wide`() {
        assertEquals(32, CoverSeedMath.DECODE_WIDTH_PX)
        assertEquals(0.15, CoverSeedMath.BASE_WEIGHT)
    }
}
