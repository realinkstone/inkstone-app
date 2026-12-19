package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.StripGeometry
import kotlin.test.Test
import kotlin.test.assertEquals

class ViewportMathTest {
    private val geometry = StripGeometry(listOf(1.0, 1.0, 1.0), columnWidth = 1000.0, gap = 0.0, devicePixelRatio = 1.0)

    @Test
    fun `the offset is the top of the first visible row less how far it has moved up`() {
        assertEquals(1500.0, ViewportMath.stripOffsetPx(geometry, anchorRow = 1, anchorTopPx = -500))
        assertEquals(1000.0, ViewportMath.stripOffsetPx(geometry, anchorRow = 1, anchorTopPx = 0))
    }

    @Test
    fun `a row below the top edge never makes the offset negative`() {
        assertEquals(0.0, ViewportMath.stripOffsetPx(geometry, anchorRow = 0, anchorTopPx = 40))
    }

    @Test
    fun `the extent is the strip less one viewport`() {
        assertEquals(1000.0, ViewportMath.stripExtentPx(geometry, viewportHeightPx = 2000))
    }

    @Test
    fun `a strip that fits its viewport has an extent of 0`() {
        assertEquals(0.0, ViewportMath.stripExtentPx(geometry, viewportHeightPx = 3000))
        assertEquals(0.0, ViewportMath.stripExtentPx(geometry, viewportHeightPx = 5000))
    }

    @Test
    fun `a strip reports dp and never a share`() {
        val report = ViewportMath.strip("c1", page = 4, extentPx = 6000.0, offsetPx = 3000.0, density = 3f, lastPageDecoded = true)
        assertEquals(2000.0, report.extent)
        assertEquals(1000.0, report.offset)
        assertEquals(0, report.cellCount)
        assertEquals(4, report.page)
        assertEquals(true, report.lastPageDecoded)
    }

    @Test
    fun `a pager reports its cell and its cell count`() {
        val report = ViewportMath.paged("c1", page = 6, cell = 6, cellCount = 20, lastPageDecoded = false)
        assertEquals(6, report.cell)
        assertEquals(20, report.cellCount)
        assertEquals(0.0, report.extent)
        assertEquals(0.0, report.offset)
    }

    @Test
    fun `a pager always counts at least one cell`() {
        assertEquals(1, ViewportMath.paged("c1", 0, 0, 0, false).cellCount)
    }
}
