package moe.boundless.core.model.reader

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The zoom button and double tap arithmetic, from `reader_zoom_buttons_test` and the double tap handler. */
class ZoomMathTest {
    private fun close(
        expected: Double,
        actual: Double,
    ) = assertTrue(abs(expected - actual) < 1e-6, "expected $expected but was $actual")

    @Test
    fun `zooming in multiplies by one and a half and is held at four`() {
        close(1.5, ZoomTransform.stepScale(1.0, zoomIn = true, minScale = 0.8))
        close(4.0, ZoomTransform.stepScale(3.5, zoomIn = true, minScale = 0.8))
    }

    @Test
    fun `zooming out divides and is held at the minimum`() {
        close(1.0, ZoomTransform.stepScale(1.5, zoomIn = false, minScale = 0.8))
        close(0.8, ZoomTransform.stepScale(0.9, zoomIn = false, minScale = 0.8))
        close(1.0, ZoomTransform.stepScale(1.0, zoomIn = false, minScale = 1.0))
    }

    @Test
    fun `crossing one lands on one first`() {
        close(1.0, ZoomTransform.stepScale(0.8, zoomIn = true, minScale = 0.8))
        close(1.0, ZoomTransform.stepScale(1.2, zoomIn = false, minScale = 0.8))
    }

    @Test
    fun `a step at a limit changes nothing`() {
        val atMax = ZoomTransform(4.0, -300.0, -500.0)

        assertEquals(atMax, ZoomTransform.stepTransform(atMax, 400.0, 800.0, zoomIn = true, disableZoomOut = false))
    }

    @Test
    fun `a step in zooms about the middle and stays covering the screen`() {
        val next = ZoomTransform.stepTransform(ZoomTransform.Identity, 400.0, 800.0, zoomIn = true, disableZoomOut = false)

        close(1.5, next.scale)
        close(-200.0 * 0.5, next.translateX)
        close(-400.0 * 0.5, next.translateY)
    }

    @Test
    fun `a page shrunk below one sits centred`() {
        val next = ZoomTransform.stepTransform(ZoomTransform.Identity, 400.0, 800.0, zoomIn = false, disableZoomOut = false)

        assertTrue(next.scale < 1.0)
        close(400.0 * (1 - next.scale) / 2, next.translateX)
    }

    @Test
    fun `a double tap zooms to two and a half about the finger`() {
        val next = ZoomTransform.doubleTap(ZoomTransform.Identity, 100.0, 200.0)

        close(2.5, next.scale)
        val (cx, cy) = next.contentPointAt(100.0, 200.0)
        close(100.0, cx)
        close(200.0, cy)
    }

    @Test
    fun `a double tap on a zoomed page returns to one keeping the spot of a tall page`() {
        val zoomed = ZoomTransform(2.5, -150.0, -300.0)
        val next = ZoomTransform.doubleTap(zoomed, 100.0, 200.0, overflow = 600.0)

        close(1.0, next.scale)
        assertEquals(0.0, next.translateX)
        assertTrue(next.translateY in -600.0..0.0)
    }

    @Test
    fun `the wide page zoom keeps the anchored point where it was`() {
        val zoom = ZoomTransform.anchoredWideZoom(target = 2.0, anchorFraction = 1.0, cellWidth = 400.0, cellHeight = 800.0)

        close(2.0, zoom.scale)
        // The right edge point x = 400 maps to 2 * 400 - 400 = 400: it stays on the right edge.
        close(400.0, zoom.scale * 400.0 + zoom.translateX)
        close(ZoomTransform.wideZoomTarget(3.0), 2.2)
        close(ZoomTransform.wideZoomTarget(1.2), 1.4)
    }

    @Test
    fun `automatic zoom start follows the reading direction`() {
        close(1.0, ZoomTransform.zoomAnchorFraction(ZoomStartPosition.Automatic, ComicReadingMode.PagedRtl))
        close(0.0, ZoomTransform.zoomAnchorFraction(ZoomStartPosition.Automatic, ComicReadingMode.LongStrip))
        close(0.5, ZoomTransform.zoomAnchorFraction(ZoomStartPosition.Centre, ComicReadingMode.PagedLtr))
    }
}
