package moe.boundless.data.upscale

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpscaleRulesTest {
    private val max = 16_384

    @Test
    fun `an animation is never upscaled whatever its size`() {
        assertEquals(UpscaleSkip.Animated, UpscaleRules.skipFor(SourceHeader(100, 100, frames = 3), 1000, 0, max))
    }

    @Test
    fun `a source as large as it is shown both ways is left alone`() {
        assertEquals(UpscaleSkip.LargeEnough, UpscaleRules.skipFor(SourceHeader(1080, 1500), 1080, 1500, max))
        assertEquals(UpscaleSkip.LargeEnough, UpscaleRules.skipFor(SourceHeader(1080, 3000), 1000, 0, max))
        assertNull(UpscaleRules.skipFor(SourceHeader(600, 900), 1080, 1500, max))
        // One side short is enough to want more pixels: a cover cropped into a taller tile counts its height.
        assertNull(UpscaleRules.skipFor(SourceHeader(1200, 900), 1080, 1500, max))
    }

    @Test
    fun `a target of zero asks nothing of that side`() {
        assertNull(UpscaleRules.skipFor(SourceHeader(600, 900), 1080, 0, max))
        assertEquals(UpscaleSkip.LargeEnough, UpscaleRules.skipFor(SourceHeader(600, 900), 0, 0, max))
    }

    @Test
    fun `doubling past the texture limit or the pixel budget is too large`() {
        assertEquals(UpscaleSkip.TooLarge, UpscaleRules.skipFor(SourceHeader(1000, 8192), 2000, 0, max))
        assertEquals(UpscaleSkip.TooLarge, UpscaleRules.skipFor(SourceHeader(2001, 2001), 4000, 0, max))
        assertNull(UpscaleRules.skipFor(SourceHeader(2000, 2000), 4000, 0, max))
    }

    @Test
    fun `transparency is any alpha under about 98 percent`() {
        val opaque = ByteArray(16) { if (it % 4 == 3) 255.toByte() else 9 }
        assertFalse(UpscaleRules.hasTransparency(opaque))
        val faint = opaque.copyOf().also { it[7] = 252.toByte() }
        assertFalse(UpscaleRules.hasTransparency(faint))
        val clear = opaque.copyOf().also { it[7] = 200.toByte() }
        assertTrue(UpscaleRules.hasTransparency(clear))
    }

    @Test
    fun `pages are offered at 150 ms a tile and the typical page is thirty two tiles`() {
        assertTrue(UpscaleBenchmark(150, gpu = false).fastEnoughForPages)
        assertFalse(UpscaleBenchmark(151, gpu = true).fastEnoughForPages)
        assertEquals(4_800L, UpscaleBenchmark(150, gpu = false).typicalPageMillis)
    }
}
