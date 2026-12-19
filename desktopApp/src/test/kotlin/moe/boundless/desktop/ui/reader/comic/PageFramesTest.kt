package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.PageFit
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PageFramesTest {
    private fun close(
        expected: Double,
        actual: Double,
    ) = assertTrue(abs(expected - actual) <= 1e-6, "expected $expected but was $actual")

    @Test
    fun `contain fits the whole page and centres it`() {
        val r = PageFrames.dest(PageFit.Contain, 1000.0, 2000.0, 400.0, 400.0, null)
        close(200.0, r.width)
        close(400.0, r.height)
        close(100.0, r.left)
        close(0.0, r.top)
    }

    @Test
    fun `fill stretches to the box`() {
        val r = PageFrames.dest(PageFit.Fill, 1000.0, 2000.0, 400.0, 300.0, null)
        assertEquals(FrameRect(0.0, 0.0, 400.0, 300.0), r)
    }

    @Test
    fun `fit width spans the box and centres a page a little too tall`() {
        val r = PageFrames.dest(PageFit.FitWidth, 1000.0, 1100.0, 400.0, 400.0, null)
        close(400.0, r.width)
        close(440.0, r.height)
        close(-20.0, r.top)
    }

    @Test
    fun `fit width starts a page that pans at the top`() {
        val r = PageFrames.dest(PageFit.FitWidth, 1000.0, 3000.0, 400.0, 800.0, panHeight = 1200.0)
        close(0.0, r.top)
        close(1200.0, r.height)
    }

    @Test
    fun `fit height spans the box and centres sideways`() {
        val r = PageFrames.dest(PageFit.FitHeight, 1000.0, 500.0, 400.0, 400.0, null)
        close(800.0, r.width)
        close(400.0, r.height)
        close(-200.0, r.left)
    }

    @Test
    fun `original size is one picture pixel to one box pixel and centred`() {
        val r = PageFrames.dest(PageFit.None, 300.0, 200.0, 400.0, 400.0, null)
        close(300.0, r.width)
        close(200.0, r.height)
        close(50.0, r.left)
        close(100.0, r.top)
    }

    @Test
    fun `a box or a picture with no size fills what there is`() {
        assertEquals(FrameRect(0.0, 0.0, 400.0, 300.0), PageFrames.dest(PageFit.Contain, 0.0, 100.0, 400.0, 300.0, null))
    }

    @Test
    fun `a wide page turned a quarter is fitted whole`() {
        // 1600 by 1000 turned is 1000 wide and 1600 tall: in a 400 by 800 box it scales by 0.4, so 640 by 400 before the turn.
        val r = PageFrames.rotated(1600.0, 1000.0, 400.0, 800.0)
        close(640.0, r.width)
        close(400.0, r.height)
        close(-120.0, r.left)
        close(200.0, r.top)
    }

    @Test
    fun `the overflow of a page that pans is how much taller than the box it is`() {
        close(400.0, PageFrames.overflow(1200.0, 800.0))
        close(0.0, PageFrames.overflow(null, 800.0))
        close(0.0, PageFrames.overflow(700.0, 800.0))
    }
}
