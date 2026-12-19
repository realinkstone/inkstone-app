package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The paged position rule both platforms share, from the cases of the Flutter paged scrubber and its history writes. */
class PagedProgressTest {
    @Test
    fun `the first cell is 0 and the last is 1`() {
        assertEquals(0.0, PagedProgress.fractionOf(0, 20))
        assertEquals(1.0, PagedProgress.fractionOf(19, 20))
    }

    @Test
    fun `a cell is its index over the last index and not its trailing edge`() {
        assertEquals(4.0 / 19.0, PagedProgress.fractionOf(4, 20))
        assertEquals(0.5, PagedProgress.fractionOf(1, 3))
    }

    @Test
    fun `a chapter of one cell or none is 0`() {
        assertEquals(0.0, PagedProgress.fractionOf(0, 1))
        assertEquals(0.0, PagedProgress.fractionOf(0, 0))
        assertEquals(0, PagedProgress.cellOf(0.9, 1))
        assertEquals(0, PagedProgress.cellOf(0.9, 0))
    }

    @Test
    fun `a cell out of range is held to the nearest end`() {
        assertEquals(0.0, PagedProgress.fractionOf(-3, 10))
        assertEquals(1.0, PagedProgress.fractionOf(40, 10))
    }

    @Test
    fun `a share out of range or not a number lands on an end cell`() {
        assertEquals(0, PagedProgress.cellOf(-0.2, 10))
        assertEquals(9, PagedProgress.cellOf(1.7, 10))
        assertEquals(0, PagedProgress.cellOf(Double.NaN, 10))
    }

    @Test
    fun `every cell of every length round trips through its share`() {
        for (count in 1..300) {
            for (cell in 0 until count) {
                assertEquals(cell, PagedProgress.cellOf(PagedProgress.fractionOf(cell, count), count), "cell $cell of $count")
            }
        }
    }

    @Test
    fun `half way rounds up like the Dart round so two devices agree`() {
        assertEquals(2, PagedProgress.cellOf(0.5, 4))
        assertEquals(3, PagedProgress.cellOf(0.5, 6))
        assertEquals(1, PagedProgress.cellOf(0.25, 3))
        assertEquals(5, PagedProgress.cellOf(0.5, 10))
    }

    @Test
    fun `a share between two cells lands on the nearer one`() {
        assertEquals(3, PagedProgress.cellOf(0.34, 10))
        assertEquals(4, PagedProgress.cellOf(0.42, 10))
    }

    @Test
    fun `the lookahead of a one cell chapter starts at once and otherwise follows the position`() {
        assertEquals(1.0, PagedProgress.prefetchFractionOf(0, 1))
        assertEquals(1.0, PagedProgress.prefetchFractionOf(0, 0))
        assertEquals(PagedProgress.fractionOf(3, 10), PagedProgress.prefetchFractionOf(3, 10))
    }

    @Test
    fun `the share stays inside 0 to 1 for every cell`() {
        for (cell in 0..50) assertTrue(PagedProgress.fractionOf(cell, 51) in 0.0..1.0)
    }
}
