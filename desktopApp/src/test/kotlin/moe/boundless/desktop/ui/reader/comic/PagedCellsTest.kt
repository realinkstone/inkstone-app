package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.SpreadCell
import moe.boundless.feature.reader.ReaderLanding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PagedCellsTest {
    @Test
    fun `a paged chapter has one cell for each page`() {
        val cells = PagedCells.of(ComicFixtures.chapter("a", 4))
        assertEquals(4, cells.size)
        assertEquals(listOf(0, 1, 2, 3), cells.map { it.firstPage })
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3)), cells.map { it.pages })
    }

    @Test
    fun `a cell carries the picture of its page`() {
        val chapter = ComicFixtures.chapter("a", 3)
        val cells = PagedCells.of(chapter)
        assertEquals(chapter.pages[2], cells[2].refs.single())
    }

    @Test
    fun `cell keys are unique and name the chapter`() {
        val cells = PagedCells.of(ComicFixtures.chapter("a", 5))
        assertEquals(5, cells.map { it.key }.toSet().size)
        assertEquals("c:a:3:Whole", cells[3].key)
    }

    @Test
    fun `a plan with pairs and halves gives cells of two pages and of half a page`() {
        val chapter = ComicFixtures.chapter("a", 5)
        val plan =
            listOf(
                SpreadCell(listOf(0)),
                SpreadCell(listOf(1, 2)),
                SpreadCell(listOf(3), PageHalf.Left),
                SpreadCell(listOf(3), PageHalf.Right),
                SpreadCell(listOf(4)),
            )
        val cells = PagedCells.of(chapter, plan)
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3), listOf(3), listOf(4)), cells.map { it.pages })
        assertEquals(listOf(false, true, false, false, false), cells.map { it.isSpread })
        assertEquals(listOf(chapter.pages[1], chapter.pages[2]), cells[1].refs)
        assertEquals(5, cells.map { it.key }.toSet().size)
        assertEquals("c:a:3:Left", cells[2].key)
        assertEquals(1, PagedCells.cellOfPage(cells, 2))
        assertEquals(2, PagedCells.cellOfPage(cells, 3))
    }

    @Test
    fun `no chapter has no cells`() {
        assertEquals(emptyList(), PagedCells.of(null))
    }

    @Test
    fun `a page is found in the cell that holds it`() {
        val cells = PagedCells.of(ComicFixtures.chapter("a", 6))
        assertEquals(4, PagedCells.cellOfPage(cells, 4))
    }

    @Test
    fun `a page out of range lands on the nearest cell`() {
        val cells = PagedCells.of(ComicFixtures.chapter("a", 6))
        assertEquals(5, PagedCells.cellOfPage(cells, 99))
        assertEquals(0, PagedCells.cellOfPage(cells, -3))
        assertEquals(0, PagedCells.cellOfPage(emptyList(), 4))
    }

    @Test
    fun `the landing names the chapter a paged layout shows`() {
        val book =
            ComicFixtures.book(
                ComicFixtures.chapter("a", 2),
                ComicFixtures.chapter("b", 2),
                landing = ReaderLanding(id = 1, chapterId = "b", page = 0, fraction = null),
            )
        assertEquals("b", PagedCells.chapterOf(book, preferred = "a")?.chapterId)
    }

    @Test
    fun `without a landing the chapter that was in view is shown and then the first`() {
        val book = ComicFixtures.book(ComicFixtures.chapter("a", 2), ComicFixtures.chapter("b", 2))
        assertEquals("b", PagedCells.chapterOf(book, preferred = "b")?.chapterId)
        assertEquals("a", PagedCells.chapterOf(book, preferred = "gone")?.chapterId)
        assertEquals("a", PagedCells.chapterOf(book, preferred = null)?.chapterId)
    }

    @Test
    fun `an empty book shows no chapter`() {
        assertNull(PagedCells.chapterOf(ComicFixtures.book()))
    }
}
