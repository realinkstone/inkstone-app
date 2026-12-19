package moe.boundless.feature.reader.rules

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When a viewport is reported and what a report means: the contract that keeps a chapter that never scrolls alive. */
class ViewportRulesTest {
    private fun strip(
        extent: Double = 4000.0,
        offset: Double = 0.0,
        page: Int = 0,
        decoded: Boolean = false,
        chapter: String = "c1",
    ) = ReaderEvent.ComicViewport(chapter, page, cell = 0, cellCount = 0, extent = extent, offset = offset, lastPageDecoded = decoded)

    private fun paged(
        cell: Int,
        cellCount: Int,
    ) = ReaderEvent.ComicViewport("c1", page = cell, cell = cell, cellCount = cellCount)

    private fun novel(
        paragraph: Int = 0,
        offset: Int = 0,
        fraction: Double = 0.0,
        page: Int = -1,
        pageCount: Int = 0,
        extent: Double = 0.0,
        scrollOffset: Double = 0.0,
    ) = ReaderEvent.NovelViewport(paragraph, offset, fraction, page, pageCount, extent, scrollOffset)

    @Test
    fun `the first report is always sent`() {
        assertTrue(ViewportReport.comicChanged(null, strip()))
        assertTrue(ViewportReport.novelChanged(null, novel()))
    }

    @Test
    fun `a report that repeats the last one is not sent`() {
        assertFalse(ViewportReport.comicChanged(strip(offset = 100.0), strip(offset = 100.0)))
        assertFalse(ViewportReport.comicChanged(paged(2, 10), paged(2, 10)))
        assertFalse(ViewportReport.novelChanged(novel(2, 10, 0.3), novel(2, 10, 0.3)))
    }

    @Test
    fun `the page the cell and the chapter each count as a change`() {
        assertTrue(ViewportReport.comicChanged(strip(page = 3), strip(page = 4)))
        assertTrue(ViewportReport.comicChanged(paged(2, 10), paged(3, 10)))
        assertTrue(ViewportReport.comicChanged(paged(2, 10), paged(2, 11)))
        assertTrue(ViewportReport.comicChanged(strip(chapter = "c1"), strip(chapter = "c2")))
    }

    @Test
    fun `a page that finishes decoding is a change even though nothing scrolled`() {
        val before = strip(extent = 0.0, offset = 0.0, decoded = false)
        val after = strip(extent = 0.0, offset = 0.0, decoded = true)

        assertTrue(ViewportReport.comicChanged(before, after))
    }

    @Test
    fun `a layout that changes the extent is a change even though the offset stayed`() {
        assertTrue(ViewportReport.comicChanged(strip(extent = 1800.0), strip(extent = 0.0)))
    }

    @Test
    fun `an offset counts at a whole point and a smaller move is noise`() {
        assertFalse(ViewportReport.comicChanged(strip(offset = 100.0), strip(offset = 100.4)))
        assertTrue(ViewportReport.comicChanged(strip(offset = 100.0), strip(offset = 101.0)))
    }

    @Test
    fun `the true bottom zone is reachable one point at a time on a very long strip`() {
        val away = strip(extent = 100_000.0, offset = 99_910.0)
        val inside = strip(extent = 100_000.0, offset = 99_970.0)

        assertTrue(ViewportReport.comicChanged(away, inside))
    }

    @Test
    fun `a novel reports a new place a new page or a new extent`() {
        assertTrue(ViewportReport.novelChanged(novel(1, 0), novel(1, 40)))
        assertTrue(ViewportReport.novelChanged(novel(1, 0), novel(2, 0)))
        assertTrue(ViewportReport.novelChanged(novel(page = 2, pageCount = 9), novel(page = 3, pageCount = 9)))
        assertTrue(ViewportReport.novelChanged(novel(page = 2, pageCount = 9), novel(page = 2, pageCount = 10)))
        assertTrue(ViewportReport.novelChanged(novel(extent = 900.0), novel(extent = 0.0)))
        assertTrue(ViewportReport.novelChanged(novel(scrollOffset = 10.0), novel(scrollOffset = 12.0)))
        assertFalse(ViewportReport.novelChanged(novel(fraction = 0.30000), novel(fraction = 0.30001)))
        assertTrue(ViewportReport.novelChanged(novel(fraction = 0.30), novel(fraction = 0.31)))
    }

    @Test
    fun `a paged comic writes its cell over the last cell whatever the renderer is`() {
        val progress = ViewportProgress.comic(paged(4, 20), pageCount = 20)

        assertEquals(ReaderProgress(fraction = 4.0 / 19.0, page = 4, pageCount = 20, cellCount = 20), progress)
    }

    @Test
    fun `a one cell paged chapter is at 0 and the last cell is 1`() {
        assertEquals(0.0, ViewportProgress.comic(paged(0, 1), pageCount = 1).fraction)
        assertEquals(1.0, ViewportProgress.comic(paged(19, 20), pageCount = 20).fraction)
    }

    @Test
    fun `a strip reads its scroll over its extent and counts no pages`() {
        val progress = ViewportProgress.comic(strip(extent = 4000.0, offset = 1000.0, page = 3), pageCount = 40)

        assertEquals(ReaderProgress(fraction = 0.25, page = -1, pageCount = 0, cellCount = 0), progress)
    }

    @Test
    fun `a stitched strip reads the share of the chapter in view and not of the whole strip`() {
        // Two chapters on a 10000 strip: the second starts at 5000 and scrolls 4000 through itself.
        val start =
            ReaderEvent.ComicViewport("c2", 0, 0, 0, extent = 10000.0, offset = 5000.0, chapterStart = 5000.0, chapterExtent = 4000.0)
        val middle = start.copy(offset = 7000.0)
        val past = start.copy(offset = 9800.0)

        assertEquals(0.0, ViewportProgress.comic(start, pageCount = 20).fraction)
        assertEquals(0.5, ViewportProgress.comic(middle, pageCount = 20).fraction)
        assertEquals(1.0, ViewportProgress.comic(past, pageCount = 20).fraction)
    }

    @Test
    fun `a strip that fits its viewport reads as read`() {
        assertEquals(1.0, ViewportProgress.comic(strip(extent = 0.0, offset = 0.0, decoded = true), pageCount = 1).fraction)
    }

    @Test
    fun `novel text that fits one screen or one page reads as read`() {
        assertTrue(ViewportProgress.novelFits(novel(extent = 0.0)))
        assertTrue(ViewportProgress.novelFits(novel(page = 0, pageCount = 1)))
        assertEquals(1.0, ViewportProgress.novel(novel(fraction = 0.0, extent = 0.0)))
        assertEquals(1.0, ViewportProgress.novel(novel(fraction = 0.0, page = 0, pageCount = 1)))
    }

    @Test
    fun `novel text longer than the screen keeps its share of the characters`() {
        assertFalse(ViewportProgress.novelFits(novel(extent = 1200.0)))
        assertFalse(ViewportProgress.novelFits(novel(page = 0, pageCount = 2)))
        assertEquals(0.4, ViewportProgress.novel(novel(fraction = 0.4, extent = 1200.0)))
        assertEquals(0.25, ViewportProgress.novel(novel(fraction = 0.25, page = 1, pageCount = 4)))
        assertEquals(1.0, ViewportProgress.novel(novel(fraction = 3.0, extent = 1200.0)))
    }

    // ---- Event rate: the interval while only the offset moves ----

    @Test
    fun `an offset that moves alone is held to the interval and sent when it has passed`() {
        val last = strip(offset = 100.0)
        val next = strip(offset = 140.0)

        assertFalse(ViewportReport.comicDue(last, next, sinceLastMillis = 8))
        assertFalse(ViewportReport.comicDue(last, next, sinceLastMillis = ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS - 1))
        assertTrue(ViewportReport.comicDue(last, next, sinceLastMillis = ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS))
    }

    @Test
    fun `a scroll that has come to rest sends its last offset whatever the interval`() {
        assertTrue(ViewportReport.comicDue(strip(offset = 100.0), strip(offset = 101.0), sinceLastMillis = 1, settled = true))
        assertFalse(ViewportReport.comicDue(strip(offset = 100.0), strip(offset = 100.0), sinceLastMillis = 500, settled = true))
    }

    @Test
    fun `anything the holder decides on besides the offset is sent at once`() {
        val last = strip(offset = 100.0)

        assertTrue(ViewportReport.comicDue(last, strip(offset = 100.0, page = 1), sinceLastMillis = 1))
        assertTrue(ViewportReport.comicDue(last, strip(offset = 100.0, chapter = "c2"), sinceLastMillis = 1))
        assertTrue(ViewportReport.comicDue(last, strip(offset = 100.0, decoded = true), sinceLastMillis = 1))
        assertTrue(ViewportReport.comicDue(last, strip(offset = 100.0, extent = 5000.0), sinceLastMillis = 1))
        assertTrue(ViewportReport.comicDue(paged(2, 10), paged(3, 10), sinceLastMillis = 1))
        assertTrue(ViewportReport.comicDue(null, strip(), sinceLastMillis = 0))
    }

    @Test
    fun `a change of the page together with the offset is not held back`() {
        assertTrue(ViewportReport.comicDue(strip(offset = 100.0), strip(offset = 900.0, page = 1), sinceLastMillis = 1))
    }

    @Test
    fun `a fling of two seconds at 120 Hz sends at most one report in fifty milliseconds`() {
        var last: ReaderEvent.ComicViewport? = null
        var lastAt = 0L
        var sent = 0
        for (frame in 0 until 240) {
            val now = frame * 1000L / 120
            val next = strip(offset = frame * 12.0)
            if (ViewportReport.comicDue(last, next, now - lastAt)) {
                last = next
                lastAt = now
                sent++
            }
        }

        assertTrue(sent <= 2000 / ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS.toInt() + 2, "sent $sent")
        assertTrue(sent >= 30, "sent $sent")
    }

    @Test
    fun `a novel scroll offset waits for the interval and a new place does not`() {
        val last = novel(paragraph = 4, offset = 10, fraction = 0.20, extent = 9000.0, scrollOffset = 1800.0)

        assertFalse(ViewportReport.novelDue(last, novel(4, 10, 0.2005, extent = 9000.0, scrollOffset = 1810.0), sinceLastMillis = 10))
        assertTrue(ViewportReport.novelDue(last, novel(4, 10, 0.2005, extent = 9000.0, scrollOffset = 1810.0), sinceLastMillis = 50))
        assertTrue(ViewportReport.novelDue(last, novel(5, 0, 0.21, extent = 9000.0, scrollOffset = 1900.0), sinceLastMillis = 10))
        assertTrue(ViewportReport.novelDue(last, novel(4, 10, 0.2005, extent = 9000.0, scrollOffset = 1810.0), 10, settled = true))
        assertTrue(ViewportReport.novelDue(null, novel(), sinceLastMillis = 0))
    }

    @Test
    fun `a novel page turn and a new extent are sent at once`() {
        val last = novel(paragraph = 1, offset = 0, fraction = 0.1, page = 2, pageCount = 10)

        assertTrue(ViewportReport.novelDue(last, novel(2, 0, 0.2, page = 3, pageCount = 10), sinceLastMillis = 1))
        assertTrue(ViewportReport.novelDue(novel(extent = 100.0), novel(extent = 400.0), sinceLastMillis = 1))
    }
}
