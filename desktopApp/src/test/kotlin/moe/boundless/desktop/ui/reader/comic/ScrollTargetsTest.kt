package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.StripGeometry
import kotlin.test.Test
import kotlin.test.assertEquals

class ScrollTargetsTest {
    private val geometry = StripGeometry(listOf(1.0, 1.0, 1.0, 1.0), columnWidth = 100.0, gap = 0.0, devicePixelRatio = 1.0)

    @Test
    fun `a viewport share scrolls that much of the screen in the direction asked`() {
        assertEquals(2160, ScrollTargets.viewportPx(forward = true, share = 0.9, viewportHeightPx = 2400))
        assertEquals(-2400, ScrollTargets.viewportPx(forward = false, share = 1.0, viewportHeightPx = 2400))
    }

    @Test
    fun `a line is 72 dp`() {
        assertEquals(216, ScrollTargets.linePx(forward = true, density = 3f))
        assertEquals(-72, ScrollTargets.linePx(forward = false, density = 1f))
    }

    @Test
    fun `a share of the strip is held to the scrollable range`() {
        assertEquals(500.0, ScrollTargets.fractionOffsetPx(0.5, 1000.0))
        assertEquals(1000.0, ScrollTargets.fractionOffsetPx(3.0, 1000.0))
        assertEquals(0.0, ScrollTargets.fractionOffsetPx(-1.0, 1000.0))
        assertEquals(0.0, ScrollTargets.fractionOffsetPx(Double.NaN, 1000.0))
    }

    @Test
    fun `an offset is a row and the distance into it`() {
        assertEquals(StripPlace(0, 0), ScrollTargets.placeAt(geometry, 0.0))
        assertEquals(StripPlace(1, 30), ScrollTargets.placeAt(geometry, 130.0))
        assertEquals(StripPlace(3, 99), ScrollTargets.placeAt(geometry, 399.0))
    }

    @Test
    fun `an offset past the end is held in the last row`() {
        assertEquals(3, ScrollTargets.placeAt(geometry, 9000.0).row)
    }

    @Test
    fun `an empty strip has no place`() {
        val empty = StripGeometry(emptyList(), columnWidth = 100.0, gap = 0.0)
        assertEquals(StripPlace(0, 0), ScrollTargets.placeAt(empty, 50.0))
    }
}
