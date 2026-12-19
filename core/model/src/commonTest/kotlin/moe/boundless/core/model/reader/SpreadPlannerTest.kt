package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpreadPlannerTest {
    private fun pairs(
        mode: ComicReadingMode = ComicReadingMode.PagedLtr,
        spread: DualPageSpread = DualPageSpread.Always,
        isDefault: Boolean = false,
        width: Double = 400.0,
        height: Double = 800.0,
        fold: Boolean = false,
        foldable: Boolean = false,
    ) = SpreadPlanner.pairs(mode, spread, isDefault, width, height, fold, foldable)

    private fun pages(cells: List<SpreadCell>) = cells.map { it.pages }

    @Test
    fun `only the two horizontal paged layouts pair`() {
        assertTrue(pairs(mode = ComicReadingMode.PagedLtr))
        assertTrue(pairs(mode = ComicReadingMode.PagedRtl))
        assertFalse(pairs(mode = ComicReadingMode.PagedVertical))
        assertFalse(pairs(mode = ComicReadingMode.LongStrip))
        assertFalse(pairs(mode = ComicReadingMode.LongStripWithGaps))
    }

    @Test
    fun `off never pairs and always pairs in any window`() {
        assertFalse(pairs(spread = DualPageSpread.Off, width = 2000.0, height = 800.0))
        assertTrue(pairs(spread = DualPageSpread.Always, width = 300.0, height = 900.0))
    }

    @Test
    fun `landscape pairs only in a window wider than tall`() {
        assertTrue(pairs(spread = DualPageSpread.Landscape, width = 800.0, height = 400.0))
        assertFalse(pairs(spread = DualPageSpread.Landscape, width = 400.0, height = 800.0))
        assertFalse(pairs(spread = DualPageSpread.Landscape, width = 500.0, height = 500.0))
    }

    @Test
    fun `a vertical fold counts as landscape only when the reader opted in`() {
        assertFalse(pairs(spread = DualPageSpread.Landscape, width = 700.0, height = 800.0, fold = true, foldable = false))
        assertTrue(pairs(spread = DualPageSpread.Landscape, width = 700.0, height = 800.0, fold = true, foldable = true))
        assertFalse(pairs(spread = DualPageSpread.Landscape, width = 700.0, height = 800.0, fold = false, foldable = true))
    }

    @Test
    fun `the default on a tablet waits for room for two pages`() {
        assertFalse(pairs(spread = DualPageSpread.Landscape, isDefault = true, width = 850.0, height = 500.0))
        assertTrue(pairs(spread = DualPageSpread.Landscape, isDefault = true, width = 900.0, height = 500.0))
        assertTrue(pairs(spread = DualPageSpread.Landscape, isDefault = false, width = 850.0, height = 500.0))
    }

    @Test
    fun `unpaired layouts have one cell per page`() {
        val cells = SpreadPlanner.cells(4, pairing = false, separateFirstPage = true, splitWide = false, rtl = false) { false }
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3)), pages(cells))
    }

    @Test
    fun `pairs follow in order and an odd last page stands alone`() {
        val cells = SpreadPlanner.cells(5, pairing = true, separateFirstPage = false, splitWide = false, rtl = false) { false }
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), pages(cells))
    }

    @Test
    fun `the first page can stay alone before the pairs start`() {
        val cells = SpreadPlanner.cells(5, pairing = true, separateFirstPage = true, splitWide = false, rtl = false) { false }
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3, 4)), pages(cells))
    }

    @Test
    fun `a wide page stands alone and breaks the pair before it`() {
        val wide = setOf(2)
        val cells = SpreadPlanner.cells(6, pairing = true, separateFirstPage = false, splitWide = false, rtl = false) { it in wide }
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3, 4), listOf(5)), pages(cells))
        val shifted = SpreadPlanner.cells(6, pairing = true, separateFirstPage = false, splitWide = false, rtl = false) { it == 1 }
        assertEquals(listOf(listOf(0), listOf(1), listOf(2, 3), listOf(4, 5)), pages(shifted))
    }

    @Test
    fun `a wide page splits in two cells when pairing is off and the reader asked`() {
        val ltr = SpreadPlanner.cells(3, pairing = false, separateFirstPage = false, splitWide = true, rtl = false) { it == 1 }
        assertEquals(listOf(listOf(0), listOf(1), listOf(1), listOf(2)), pages(ltr))
        assertEquals(listOf(PageHalf.Whole, PageHalf.Left, PageHalf.Right, PageHalf.Whole), ltr.map { it.half })
        val rtl = SpreadPlanner.cells(3, pairing = false, separateFirstPage = false, splitWide = true, rtl = true) { it == 1 }
        assertEquals(listOf(PageHalf.Whole, PageHalf.Right, PageHalf.Left, PageHalf.Whole), rtl.map { it.half })
    }

    @Test
    fun `the first page is never split and pairing wins over splitting`() {
        val first = SpreadPlanner.cells(2, pairing = false, separateFirstPage = false, splitWide = true, rtl = false) { it == 0 }
        assertEquals(listOf(listOf(0), listOf(1)), pages(first))
        val paired = SpreadPlanner.cells(3, pairing = true, separateFirstPage = false, splitWide = true, rtl = false) { it == 1 }
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), pages(paired))
        assertTrue(paired.all { it.half == PageHalf.Whole })
    }

    @Test
    fun `an empty chapter has no cells and the cell of a page is found`() {
        assertTrue(SpreadPlanner.cells(0, pairing = true, separateFirstPage = true, splitWide = true, rtl = false) { false }.isEmpty())
        val cells = SpreadPlanner.cells(5, pairing = true, separateFirstPage = true, splitWide = false, rtl = false) { false }
        assertEquals(0, SpreadPlanner.cellOfPage(cells, 0))
        assertEquals(1, SpreadPlanner.cellOfPage(cells, 2))
        assertEquals(2, SpreadPlanner.cellOfPage(cells, 3))
        assertEquals(2, SpreadPlanner.cellOfPage(cells, 99))
        assertEquals(0, SpreadPlanner.cellOfPage(emptyList(), 3))
    }

    @Test
    fun `the page label is one number or a range`() {
        assertEquals("5", SpreadPlanner.pageLabel(SpreadCell(listOf(4))))
        assertEquals("3-4", SpreadPlanner.pageLabel(SpreadCell(listOf(2, 3))))
    }
}
