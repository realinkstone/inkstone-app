package moe.boundless.desktop.ui.reader.comic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The zoom buttons of `reader_zoom_buttons_test`: each is dimmed at its limit and half opaque when the controls are hidden. */
class ZoomLimitsTest {
    @Test
    fun `minus is dimmed at the floor and plus at the ceiling`() {
        val atRest = ZoomLimits.buttons(1.0, disableZoomOut = true)
        assertTrue(atRest.canZoomIn)
        assertFalse(atRest.canZoomOut)
        val atMax = ZoomLimits.buttons(4.0, disableZoomOut = true)
        assertFalse(atMax.canZoomIn)
        assertTrue(atMax.canZoomOut)
    }

    @Test
    fun `both buttons answer between the limits`() {
        val zoomed = ZoomLimits.buttons(2.0, disableZoomOut = true)
        assertTrue(zoomed.canZoomIn)
        assertTrue(zoomed.canZoomOut)
    }

    @Test
    fun `minus works below 1x unless zooming out is disabled`() {
        assertTrue(ZoomLimits.buttons(1.0, disableZoomOut = false).canZoomOut)
        assertFalse(ZoomLimits.buttons(0.8, disableZoomOut = false).canZoomOut)
        assertEquals(0.8, ZoomLimits.minScale(disableZoomOut = false))
        assertEquals(1.0, ZoomLimits.minScale(disableZoomOut = true))
    }

    @Test
    fun `a scale a hair short of a limit is already at it`() {
        assertFalse(ZoomLimits.canZoomIn(3.995))
        assertFalse(ZoomLimits.canZoomOut(1.005, 1.0))
        assertTrue(ZoomLimits.canZoomIn(3.9))
    }

    @Test
    fun `the buttons are half opaque while the controls are hidden`() {
        assertEquals(1f, ZoomLimits.buttonAlpha(chromeVisible = true))
        assertEquals(0.5f, ZoomLimits.buttonAlpha(chromeVisible = false))
    }

    @Test
    fun `a page past 1x by a hair counts as zoomed in`() {
        assertFalse(ZoomLimits.isZoomedIn(1.0))
        assertFalse(ZoomLimits.isZoomedIn(1.01))
        assertTrue(ZoomLimits.isZoomedIn(1.02))
    }

    @Test
    fun `the buttons are 46 dp`() {
        assertEquals(46, ZoomLimits.BUTTON_SIZE_DP)
    }
}
