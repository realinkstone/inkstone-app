package moe.boundless.kmp.ui.panel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EdgeBlurBandsTest {
    @Test
    fun `the bands get shorter and blurrier toward the edge`() {
        val reaches = List(EdgeBlurBands.BANDS) { EdgeBlurBands.reachDp(it, 1f) }
        val radii = List(EdgeBlurBands.BANDS) { EdgeBlurBands.radiusDp(it, 1f) }

        assertEquals(reaches.sortedDescending(), reaches)
        assertEquals(radii.sorted(), radii)
        assertEquals(EdgeBlurBands.REACH.value, reaches.first())
        assertEquals(EdgeBlurBands.RADIUS.value, radii.last())
        assertEquals(EdgeBlurBands.REACH.value / EdgeBlurBands.BANDS, reaches.last())
    }

    @Test
    fun `a stronger blur is wider and a weaker one narrower`() {
        assertTrue(EdgeBlurBands.radiusDp(2, 1.6f) > EdgeBlurBands.radiusDp(2, 1f))
        assertTrue(EdgeBlurBands.reachDp(2, 1.6f) > EdgeBlurBands.reachDp(2, 1f))
        assertEquals(0f, EdgeBlurBands.radiusDp(4, 0f))
        assertTrue(EdgeBlurBands.reachDp(0, 0.5f) < EdgeBlurBands.reachDp(0, 1f))
    }

    @Test
    fun `a band fades from whole at the edge to nothing at its far end with no kink`() {
        assertEquals(1f, EdgeBlurBands.shown(0f))
        assertEquals(0f, EdgeBlurBands.shown(1f))
        assertEquals(0.5f, EdgeBlurBands.shown(0.5f), 1e-6f)
        val stops = EdgeBlurBands.stops
        assertEquals(0f, stops.first().first)
        assertEquals(1f, stops.last().first)
        assertTrue(stops.zipWithNext().all { (a, b) -> b.second <= a.second }, "the blur only ever fades away from the edge")
        assertEquals(1f, EdgeBlurBands.shown(-3f))
        assertEquals(0f, EdgeBlurBands.shown(9f))
    }

    @Test
    fun `layers blur from Android 12 and not before`() {
        assertFalse(EdgeBlurBands.supported(30))
        assertTrue(EdgeBlurBands.supported(31))
        assertTrue(EdgeBlurBands.supported(36))
    }

    @Test
    fun `the top blur is off at the top of a list and whole once the first row has gone`() {
        assertEquals(0f, EdgeStrength.top(0, 0, 48f))
        assertEquals(0.5f, EdgeStrength.top(0, 24, 48f))
        assertEquals(1f, EdgeStrength.top(0, 400, 48f))
        assertEquals(1f, EdgeStrength.top(2, 0, 48f))
        assertEquals(0f, EdgeStrength.top(0, 0, 0f))
        assertEquals(1f, EdgeStrength.top(0, 1, 0f))
    }

    @Test
    fun `the bottom blur is off at the end of a list and whole while more lies below`() {
        assertEquals(0f, EdgeStrength.bottom(0f, 48f))
        assertEquals(0.25f, EdgeStrength.bottom(12f, 48f))
        assertEquals(1f, EdgeStrength.bottom(EdgeStrength.FAR, 48f))
        assertEquals(0f, EdgeStrength.bottom(500f, 0f))
    }

    @Test
    fun `how much lies below a list is far while rows are left and the overhang at the end`() {
        assertEquals(EdgeStrength.FAR, EdgeStrength.hiddenBelow(lastIndex = 3, lastBottomPx = 900, total = 10, viewportEndPx = 1000))
        assertEquals(0f, EdgeStrength.hiddenBelow(lastIndex = 9, lastBottomPx = 1000, total = 10, viewportEndPx = 1000))
        assertEquals(40f, EdgeStrength.hiddenBelow(lastIndex = 9, lastBottomPx = 1040, total = 10, viewportEndPx = 1000))
        assertEquals(0f, EdgeStrength.hiddenBelow(lastIndex = null, lastBottomPx = 0, total = 0, viewportEndPx = 1000))
        assertEquals(0f, EdgeStrength.hiddenBelow(lastIndex = 9, lastBottomPx = 700, total = 10, viewportEndPx = 1000))
    }
}
