package moe.boundless.feature.reader.rules

import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals

/** A strip's progress follows its pages when the strip counts them, so pages loading further on cannot pull it back. */
class StripPageProgressTest {
    private fun strip(
        offset: Double,
        extent: Double,
        pageFraction: Double = -1.0,
    ) = ReaderEvent.ComicViewport("c", page = 0, cell = 0, cellCount = 0, extent = extent, offset = offset, pageFraction = pageFraction)

    @Test
    fun `the page count wins over the height`() {
        // Half way down by height, but a quarter through by pages.
        assertEquals(0.25, ViewportProgress.comic(strip(offset = 500.0, extent = 1000.0, pageFraction = 0.25), 40).fraction)
    }

    @Test
    fun `a taller page further on leaves the progress where it was`() {
        val before = ViewportProgress.comic(strip(offset = 500.0, extent = 1000.0, pageFraction = 0.25), 40).fraction
        val after = ViewportProgress.comic(strip(offset = 500.0, extent = 4000.0, pageFraction = 0.25), 40).fraction
        assertEquals(before, after)
    }

    @Test
    fun `a strip that sends no page count keeps the height`() {
        assertEquals(0.5, ViewportProgress.comic(strip(offset = 500.0, extent = 1000.0), 40).fraction)
    }
}
