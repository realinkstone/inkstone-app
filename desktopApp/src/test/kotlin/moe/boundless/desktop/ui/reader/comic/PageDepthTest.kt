package moe.boundless.desktop.ui.reader.comic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PageDepthTest {
    @Test
    fun `the share of a slide is the part past the cell`() {
        assertEquals(0f, PageDepth.share(3f), 1e-6f)
        assertEquals(0.25f, PageDepth.share(3.25f), 1e-6f)
    }

    @Test
    fun `the page on top keeps the pace of the pager and the one under moves only part of the way`() {
        assertEquals(-250f, PageDepth.topShift(1000f, 0.25f, 1f), 1e-3f)
        assertEquals(250f, PageDepth.topShift(1000f, 0.25f, -1f), 1e-3f)
        assertEquals(0.75f * 1000f * PageDepth.PARALLAX, PageDepth.underShift(1000f, 0.25f, 1f), 1e-3f)
        assertEquals(0f, PageDepth.underShift(1000f, 1f, 1f), 1e-3f)
    }

    @Test
    fun `the page under darkens until it is uncovered`() {
        assertEquals(PageDepth.DIM, PageDepth.dimAlpha(0f), 1e-6f)
        assertEquals(0f, PageDepth.dimAlpha(1f), 1e-6f)
        assertTrue(PageDepth.dimAlpha(0.5f) < PageDepth.dimAlpha(0.25f))
    }

    @Test
    fun `the edge shadow is absent at the ends of the slide and full in the middle`() {
        assertEquals(0f, PageDepth.edgeAlpha(0f), 1e-6f)
        assertEquals(0f, PageDepth.edgeAlpha(1f), 1e-6f)
        assertEquals(PageDepth.EDGE_ALPHA, PageDepth.edgeAlpha(0.5f), 1e-6f)
        assertTrue(PageDepth.edgeAlpha(0.05f) in 0f..PageDepth.EDGE_ALPHA)
    }
}
