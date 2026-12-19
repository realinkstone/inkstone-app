package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.CropInsets
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cases of `comic_page_rendering_test` for the crop split, and the crop arithmetic over the shared scan. */
class CropPlanTest {
    private fun close(
        expected: Double,
        actual: Double,
    ) = assertTrue(abs(expected - actual) <= 1e-9, "expected $expected but was $actual")

    @Test
    fun `an old save with crop on crops the long strip too`() {
        val s = ComicReaderSettings(cropBorders = true, cropAmount = 5.0)
        assertEquals(CropPlan.Fixed(5.0), CropPlan.of(s, strip = true))
        assertEquals(CropPlan.Fixed(5.0), CropPlan.of(s, strip = false))
    }

    @Test
    fun `crop in long strip off stops only the long strip`() {
        val s = ComicReaderSettings(cropBorders = true, cropBordersLongStrip = false)
        assertEquals(CropPlan.Off, CropPlan.of(s, strip = true))
        assertEquals(CropPlan.Fixed(5.0), CropPlan.of(s, strip = false))
    }

    @Test
    fun `crop in long strip alone leaves the paged modes uncropped`() {
        val s = ComicReaderSettings(cropBorders = false, cropBordersLongStrip = true)
        assertEquals(CropPlan.Fixed(5.0), CropPlan.of(s, strip = true))
        assertEquals(CropPlan.Off, CropPlan.of(s, strip = false))
    }

    @Test
    fun `nothing is cropped by default`() {
        assertEquals(CropPlan.Off, CropPlan.of(ComicReaderSettings(), strip = true))
        assertEquals(CropPlan.Off, CropPlan.of(ComicReaderSettings(), strip = false))
    }

    @Test
    fun `auto detect keeps the fixed amount as the fallback`() {
        val s = ComicReaderSettings(cropBorders = true, autoDetectCropAmount = true, cropAmount = 8.0)
        assertEquals(CropPlan.Auto(8.0), CropPlan.of(s, strip = false))
    }

    @Test
    fun `a fixed crop scales about the centre`() {
        val draw = assertNotNull(CropMath.fixed(10.0))
        close(1 / 0.8, draw.scale)
        close(0.5, draw.pivotX)
        close(0.5, draw.pivotY)
    }

    @Test
    fun `no amount is no crop`() {
        assertNull(CropMath.fixed(0.0))
    }

    @Test
    fun `a scanned crop scales to fill and anchors the surviving content`() {
        val draw = assertNotNull(CropMath.scanned(CropInsets(left = 0.1, top = 0.0, right = 0.0, bottom = 0.0)))
        close(1 / 0.9, draw.scale)
        // All the border is on the left, so the page is anchored at its right edge.
        close(1.0, draw.pivotX)
    }

    @Test
    fun `a page with no border is not scaled`() {
        assertNull(CropMath.scanned(CropInsets(0.0, 0.0, 0.0, 0.0)))
    }

    @Test
    fun `while the scan runs the fixed crop shows and then the real one swaps in`() {
        val plan = CropPlan.Auto(5.0)
        close(1 / 0.9, assertNotNull(CropMath.draw(plan, null)).scale)
        close(1 / 0.7, assertNotNull(CropMath.draw(plan, CropInsets(0.15, 0.0, 0.15, 0.0))).scale)
    }

    @Test
    fun `a scan that found no border shows the page whole`() {
        assertNull(CropMath.draw(CropPlan.Auto(5.0), CropInsets(0.0, 0.0, 0.0, 0.0)))
        assertNull(CropMath.draw(CropPlan.Off, CropInsets(0.2, 0.2, 0.2, 0.2)))
    }
}
