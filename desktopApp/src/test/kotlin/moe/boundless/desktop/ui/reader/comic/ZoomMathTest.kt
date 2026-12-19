package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.DoubleTapAnimationSpeed
import moe.boundless.core.model.reader.ZoomTransform
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ZoomMathTest {
    private fun close(
        expected: Double,
        actual: Double,
        tolerance: Double = 1e-9,
    ) = assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    @Test
    fun `a strip never translates vertically`() {
        val clamped = ZoomMath.stripClamp(ZoomTransform(2.0, -100.0, -300.0), 400.0, 0.8)
        assertEquals(0.0, clamped.translateY)
        assertEquals(-100.0, clamped.translateX)
    }

    @Test
    fun `a zoomed strip keeps covering the viewport sideways`() {
        val far = ZoomMath.stripClamp(ZoomTransform(2.0, -900.0, 0.0), 400.0, 0.8)
        assertEquals(-400.0, far.translateX)
        val past = ZoomMath.stripClamp(ZoomTransform(2.0, 50.0, 0.0), 400.0, 0.8)
        assertEquals(0.0, past.translateX)
    }

    @Test
    fun `a strip zoomed out sits centred and stops at the floor`() {
        val out = ZoomMath.stripClamp(ZoomTransform(0.5, 7.0, 0.0), 400.0, 0.8)
        close(0.8, out.scale)
        close(40.0, out.translateX)
        val held = ZoomMath.stripClamp(ZoomTransform(0.5, 7.0, 0.0), 400.0, 1.0)
        close(1.0, held.scale)
        close(0.0, held.translateX)
    }

    @Test
    fun `a pinch about a point keeps the spot under the fingers`() {
        val zoom = ZoomMath.stripScaleAbout(ZoomTransform.Identity, 2.0, 100.0, 300.0, 400.0, 0.8)
        close(2.0, zoom.transform.scale)
        // The x point 100 stays at 100: 2 * 100 + tx = 100.
        close(100.0, zoom.transform.scale * 100.0 + zoom.transform.translateX)
        // The list pixel at y 300 was 300 and is 150 at 2x, so the list scrolls by 300 - 150 to keep the same spot there.
        close(150.0, zoom.scrollBy)
    }

    @Test
    fun `zooming a strip out scrolls the list the other way`() {
        val zoom = ZoomMath.stripScaleAbout(ZoomTransform(2.0, -200.0, 0.0), 1.0, 200.0, 400.0, 400.0, 0.8)
        close(1.0, zoom.transform.scale)
        close(-200.0, zoom.scrollBy)
    }

    @Test
    fun `a pinch past the ceiling stops at 4x`() {
        val zoom = ZoomMath.stripScaleAbout(ZoomTransform(3.9, 0.0, 0.0), 9.0, 0.0, 0.0, 400.0, 0.8)
        close(4.0, zoom.transform.scale)
    }

    @Test
    fun `a strip pans sideways inside its edges`() {
        val moved = ZoomMath.stripPan(ZoomTransform(2.0, -100.0, 0.0), -80.0, 400.0, 0.8)
        close(-180.0, moved.translateX)
        val stuck = ZoomMath.stripPan(ZoomTransform(2.0, -390.0, 0.0), -80.0, 400.0, 0.8)
        close(-400.0, stuck.translateX)
    }

    @Test
    fun `a paged page keeps its extra height reachable`() {
        val clamped = ZoomMath.pagedClamp(ZoomTransform(1.0, 0.0, -900.0), 400.0, 800.0, overflow = 600.0, minScale = 1.0)
        close(-600.0, clamped.translateY)
        val up = ZoomMath.pagedClamp(ZoomTransform(1.0, 0.0, 30.0), 400.0, 800.0, overflow = 600.0, minScale = 1.0)
        close(0.0, up.translateY)
    }

    @Test
    fun `a paged page shrunk below 1x sits centred`() {
        val small = ZoomMath.pagedClamp(ZoomTransform(0.8, 3.0, 4.0), 400.0, 800.0, 0.0, 0.8)
        close(40.0, small.translateX)
        close(80.0, small.translateY)
    }

    @Test
    fun `a paged pinch zooms about the focus and stays inside the page`() {
        val zoomed = ZoomMath.pagedScaleAbout(ZoomTransform.Identity, 2.5, 100.0, 200.0, 400.0, 800.0, 0.0, 0.8)
        close(2.5, zoomed.scale)
        close(100.0, zoomed.scale * 100.0 + zoomed.translateX)
        assertTrue(zoomed.translateX >= 400.0 - 400.0 * 2.5)
    }

    @Test
    fun `a pan that hit an edge is left to the pager`() {
        val atLeftEdge = ZoomTransform(2.0, 0.0, 0.0)
        assertFalse(ZoomMath.canPanX(atLeftEdge, 400.0, dx = 10.0))
        assertTrue(ZoomMath.canPanX(atLeftEdge, 400.0, dx = -10.0))
        val atRightEdge = ZoomTransform(2.0, -400.0, 0.0)
        assertTrue(ZoomMath.canPanX(atRightEdge, 400.0, dx = 10.0))
        assertFalse(ZoomMath.canPanX(atRightEdge, 400.0, dx = -10.0))
    }

    @Test
    fun `an unzoomed page never keeps a sideways drag`() {
        assertFalse(ZoomMath.canPanX(ZoomTransform.Identity, 400.0, dx = 50.0))
        assertFalse(ZoomMath.canPanX(ZoomTransform.Identity, 400.0, dx = -50.0))
    }

    @Test
    fun `a long page pans down until its end and then hands over`() {
        val top = ZoomTransform(1.0, 0.0, 0.0)
        assertTrue(ZoomMath.canPanY(top, 800.0, overflow = 600.0, dy = -20.0))
        assertFalse(ZoomMath.canPanY(top, 800.0, overflow = 600.0, dy = 20.0))
        val bottom = ZoomTransform(1.0, 0.0, -600.0)
        assertFalse(ZoomMath.canPanY(bottom, 800.0, overflow = 600.0, dy = -20.0))
        assertTrue(ZoomMath.canPanY(bottom, 800.0, overflow = 600.0, dy = 20.0))
    }

    @Test
    fun `a page that fits does not pan up and down`() {
        assertFalse(ZoomMath.canPanY(ZoomTransform.Identity, 800.0, overflow = 0.0, dy = 20.0))
        assertFalse(ZoomMath.canPanY(ZoomTransform.Identity, 800.0, overflow = 0.0, dy = -20.0))
    }

    @Test
    fun `a tween moves each part linearly`() {
        val mid = ZoomMath.lerp(ZoomTransform.Identity, ZoomTransform(3.0, -40.0, -80.0), 0.5)
        close(2.0, mid.scale)
        close(-20.0, mid.translateX)
        close(-40.0, mid.translateY)
    }

    @Test
    fun `the double tap speed applies unless animations are off`() {
        assertEquals(200, ZoomMath.animationMillis(DoubleTapAnimationSpeed.Normal, animationsOn = true, eink = false))
        assertEquals(100, ZoomMath.animationMillis(DoubleTapAnimationSpeed.Fast, animationsOn = true, eink = false))
        assertEquals(0, ZoomMath.animationMillis(DoubleTapAnimationSpeed.None, animationsOn = true, eink = false))
        assertEquals(0, ZoomMath.animationMillis(DoubleTapAnimationSpeed.Normal, animationsOn = false, eink = false))
        assertEquals(0, ZoomMath.animationMillis(DoubleTapAnimationSpeed.Normal, animationsOn = true, eink = true))
    }

    @Test
    fun `the list of a strip is as much taller than the viewport as it can be zoomed out`() {
        assertEquals(1000, ZoomMath.listHeight(800, 0.8, strip = true))
        assertEquals(800, ZoomMath.listHeight(800, 1.0, strip = true))
        assertEquals(800, ZoomMath.listHeight(800, 0.8, strip = false))
    }

    @Test
    fun `at 1x the list scrolls into a quarter of a viewport of padding when it can zoom out`() {
        assertEquals(200, ZoomMath.listPadding(800, 0.8, 1.0, strip = true))
    }

    @Test
    fun `zoomed out to the floor the whole list shows and there is no padding`() {
        assertEquals(0, ZoomMath.listPadding(800, 0.8, 0.8, strip = true))
    }

    @Test
    fun `zoomed in the list scrolls past more so its end reaches the bottom of the zoomed view`() {
        // At 4x only 200 of the 1000 list pixels show, so 800 of padding lets the last of the content rise to them.
        assertEquals(800, ZoomMath.listPadding(800, 0.8, 4.0, strip = true))
        assertEquals(400, ZoomMath.listPadding(800, 1.0, 2.0, strip = true))
    }

    @Test
    fun `with zooming out disabled the list is the viewport and has no padding at 1x`() {
        assertEquals(0, ZoomMath.listPadding(800, 1.0, 1.0, strip = true))
    }

    @Test
    fun `a pager has no padding and a view with no height none`() {
        assertEquals(0, ZoomMath.listPadding(800, 0.8, 3.0, strip = false))
        assertEquals(0, ZoomMath.listPadding(0, 0.8, 1.0, strip = true))
    }
}
