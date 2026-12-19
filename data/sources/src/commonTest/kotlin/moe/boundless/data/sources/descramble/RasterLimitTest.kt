package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertEquals

/** The size a decoded picture may have. */
class RasterLimitTest {
    @Test
    fun `an ordinary page fits`() {
        assertEquals(true, fitsRaster(1200, 1800))
        assertEquals(true, fitsRaster(800, 40_000))
    }

    @Test
    fun `a size of zero or less does not fit`() {
        assertEquals(false, fitsRaster(0, 100))
        assertEquals(false, fitsRaster(100, 0))
        assertEquals(false, fitsRaster(-1, 100))
        assertEquals(false, fitsRaster(100, -1))
    }

    @Test
    fun `the limit is in pixels not in width or height`() {
        assertEquals(true, fitsRaster(50_000_000, 1))
        assertEquals(false, fitsRaster(50_000_001, 1))
        assertEquals(true, fitsRaster(7071, 7071))
        assertEquals(false, fitsRaster(7072, 7072))
    }

    @Test
    fun `a size that overflows 32 bits is refused instead of wrapping`() {
        assertEquals(false, fitsRaster(Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(false, fitsRaster(70_000, 70_000))
    }
}
