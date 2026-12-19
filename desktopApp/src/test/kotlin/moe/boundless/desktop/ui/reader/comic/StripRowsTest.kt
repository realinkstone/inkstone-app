package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StripRowsTest {
    private val settings = ComicReaderSettings()

    @Test
    fun `one chapter is its pages and the end block`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3)), settings)
        assertEquals(4, rows.size)
        assertTrue(rows.take(3).all { it is StripRow.Page })
        assertTrue(rows.last() is StripRow.End)
    }

    @Test
    fun `a stitched chapter follows a divider`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 2), ComicFixtures.chapter("b", 2)), settings)
        assertEquals(listOf("p", "p", "d", "p", "p", "e"), rows.map { it.key.substringBefore(':') })
        val divider = rows[2] as StripRow.Divider
        assertEquals("Chapter a", divider.ended)
        assertEquals("Chapter b", divider.next)
    }

    @Test
    fun `the divider is left out when chapter transitions are off`() {
        val off = settings.copy(alwaysShowChapterTransition = false)
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 2), ComicFixtures.chapter("b", 1)), off)
        assertTrue(rows.none { it is StripRow.Divider })
        assertEquals(4, rows.size)
    }

    @Test
    fun `the end block carries the next card or the end of the series`() {
        val open = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 1, nextLabel = "Chapter 5")), settings).last() as StripRow.End
        assertEquals("Chapter 5", open.nextLabel)
        assertEquals(false, open.endsSeries)
        val last =
            StripRows
                .of(
                    ComicFixtures.book(ComicFixtures.chapter("a", 1, endsSeries = true, nextLabel = null)),
                    settings,
                ).last() as StripRow.End
        assertEquals(true, last.endsSeries)
    }

    @Test
    fun `every key is unique across stitched chapters`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 5), ComicFixtures.chapter("b", 5)), settings)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun `a stitched chapter leaves the keys above it as they were`() {
        val before = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3)), settings)
        val after = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3), ComicFixtures.chapter("b", 3)), settings)
        assertEquals(before.take(3).map { it.key }, after.take(3).map { it.key })
    }

    @Test
    fun `a chapter with no pages is still its end block`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 0)), settings)
        assertEquals(1, rows.size)
        assertTrue(rows.single() is StripRow.End)
    }

    @Test
    fun `a page is found by chapter and number`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3), ComicFixtures.chapter("b", 3)), settings)
        assertEquals(1, StripRows.indexOfPage(rows, "a", 1))
        assertEquals(5, StripRows.indexOfPage(rows, "b", 1))
    }

    @Test
    fun `a page out of range lands on the first row of its chapter and an unknown chapter on none`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3), ComicFixtures.chapter("b", 3)), settings)
        assertEquals(4, StripRows.indexOfPage(rows, "b", 99))
        assertEquals(-1, StripRows.indexOfPage(rows, "zzz", 0))
    }

    @Test
    fun `chapters start at the row of their first page`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3), ComicFixtures.chapter("b", 2)), settings)
        assertEquals(listOf(0, 4), StripRows.chapterStarts(rows))
    }

    @Test
    fun `the page at a divider or the end is the last page above it`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3), ComicFixtures.chapter("b", 2)), settings)
        assertEquals(2, StripRows.pageAt(rows, 3))
        assertEquals(0, StripRows.pageAt(rows, 4))
        assertEquals(1, StripRows.pageAt(rows, 6))
    }

    @Test
    fun `pages are counted for each chapter`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 3), ComicFixtures.chapter("b", 2)), settings)
        assertEquals(3, StripRows.pageCount(rows, "a"))
        assertEquals(2, StripRows.pageCount(rows, "b"))
    }

    @Test
    fun `row types tell the adapter which view to make`() {
        val rows = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 1), ComicFixtures.chapter("b", 1)), settings)
        assertEquals(listOf(StripRow.TYPE_PAGE, StripRow.TYPE_DIVIDER, StripRow.TYPE_PAGE, StripRow.TYPE_END), rows.map { it.type })
    }
}
