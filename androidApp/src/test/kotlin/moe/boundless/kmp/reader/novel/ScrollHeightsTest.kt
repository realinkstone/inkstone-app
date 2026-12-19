package moe.boundless.kmp.reader.novel

import kotlin.test.Test
import kotlin.test.assertEquals

class ScrollHeightsTest {
    // Three paragraphs of 100, 50 and 200, a gap of 10, 64 above and 88 below.
    private val heights = ScrollHeights(doubleArrayOf(100.0, 50.0, 200.0), gap = 10.0, insetTop = 64.0, insetBottom = 88.0)

    @Test
    fun `the content is both insets every paragraph and the gaps between them`() {
        assertEquals(64.0 + 100 + 10 + 50 + 10 + 200 + 88, heights.total)
    }

    @Test
    fun `a paragraph starts below the inset and the paragraphs and gaps before it`() {
        assertEquals(64.0, heights.top(0))
        assertEquals(174.0, heights.top(1))
        assertEquals(234.0, heights.top(2))
    }

    @Test
    fun `a viewport taller than the content cannot scroll`() {
        assertEquals(0.0, heights.extent(1000.0))
        assertEquals(522.0 - 400.0, heights.extent(400.0))
    }

    @Test
    fun `the offset is where the paragraph is minus where it shows`() {
        // Paragraph 1 starts at 174 in the content; shown 24 below the top of the viewport the content has scrolled 150.
        assertEquals(150.0, heights.scrollOffset(1, textTop = 24.0))
        // The top of the chapter: the first paragraph shows under its inset.
        assertEquals(0.0, heights.scrollOffset(0, textTop = 64.0))
        // Scrolled so paragraph 2 starts 10 above the viewport.
        assertEquals(244.0, heights.scrollOffset(2, textTop = -10.0))
    }

    @Test
    fun `an index past the end is held to the last paragraph`() {
        assertEquals(heights.top(2), heights.top(9))
        assertEquals(heights.top(0), heights.top(-4))
    }

    @Test
    fun `a chapter with no paragraphs is only its insets`() {
        val empty = ScrollHeights(DoubleArray(0), 10.0, 64.0, 88.0)
        assertEquals(152.0, empty.total)
        assertEquals(0, empty.count)
        assertEquals(0.0, empty.extent(800.0))
    }
}
