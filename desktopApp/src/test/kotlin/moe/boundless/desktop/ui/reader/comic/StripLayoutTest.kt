package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.ScaleType
import moe.boundless.desktop.reader.PageDims
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StripLayoutTest {
    private fun close(
        expected: Double,
        actual: Double,
        tolerance: Double = 1e-6,
    ) = assertTrue(abs(expected - actual) <= tolerance, "expected $expected but was $actual")

    private fun rows(
        pages: Int,
        withEnd: Boolean = true,
    ): List<StripRow> =
        StripRows
            .of(
                ComicFixtures.book(ComicFixtures.chapter("a", pages)),
                ComicReaderSettings(),
            ).let { if (withEnd) it else it.dropLast(1) }

    @Test
    fun `a phone has no automatic inset`() {
        close(0.0, StripLayout.autoInsetDp(400.0, 800.0, large = false))
        close(0.0, StripLayout.autoInsetDp(900.0, 400.0, large = false))
    }

    @Test
    fun `a large window in portrait has none either`() {
        close(0.0, StripLayout.autoInsetDp(800.0, 1200.0, large = true))
        close(0.0, StripLayout.autoInsetDp(1000.0, 1000.0, large = true))
    }

    @Test
    fun `a large window in landscape centres a column of nine tenths of its height`() {
        // 1280 by 800: a column of 720 leaves 560 over two sides.
        close(280.0, StripLayout.autoInsetDp(1280.0, 800.0, large = true))
    }

    @Test
    fun `the column is held between 600 and 900 dp`() {
        close((1600.0 - 600.0) / 2, StripLayout.autoInsetDp(1600.0, 500.0, large = true))
        close((2400.0 - 900.0) / 2, StripLayout.autoInsetDp(2400.0, 1400.0, large = true))
    }

    @Test
    fun `the readers padding narrows the automatic column and never widens it`() {
        close(280.0, StripLayout.sideInsetDp(userPaddingDp = 40.0, autoInsetDp = 280.0, widthDp = 1440.0))
        close(300.0, StripLayout.sideInsetDp(userPaddingDp = 300.0, autoInsetDp = 280.0, widthDp = 1440.0))
        // A padding set full screen leaves a readable column in a small window, never a sliver.
        close(210.0, StripLayout.sideInsetDp(userPaddingDp = 480.0, autoInsetDp = 150.0, widthDp = 900.0))
        close(0.0, StripLayout.sideInsetDp(userPaddingDp = 480.0, autoInsetDp = 0.0, widthDp = 400.0))
        close(24.0, StripLayout.sideInsetDp(userPaddingDp = 24.0, autoInsetDp = 0.0, widthDp = 1440.0))
    }

    @Test
    fun `the column is the window less the two insets and never under a pixel`() {
        assertEquals(1000, StripLayout.columnWidthPx(1080, 40))
        assertEquals(1, StripLayout.columnWidthPx(100, 200))
    }

    @Test
    fun `the gap is the spacing in the gaps layout and none in the other`() {
        val gaps = ComicReaderSettings(readingMode = ComicReadingMode.LongStripWithGaps, pageSpacing = 12.0)
        assertEquals(36, StripLayout.gapPx(gaps, 3f))
        val plain = ComicReaderSettings(readingMode = ComicReadingMode.LongStrip, pageSpacing = 12.0)
        assertEquals(0, StripLayout.gapPx(plain, 3f))
    }

    @Test
    fun `every scale type but Original Size fits a strip page to the width`() {
        for (scale in ScaleType.entries) {
            val expected = if (scale == ScaleType.OriginalSize) PageFit.None else PageFit.FitWidth
            assertEquals(expected, StripLayout.fit(ComicReaderSettings(scaleType = scale)), "$scale")
        }
    }

    @Test
    fun `pages of 70 by 100 in a 402 wide column are 574 pixels tall each`() {
        val geometry =
            StripLayout.geometry(
                rows = rows(3, withEnd = false),
                columnWidthPx = 402,
                gapPx = 0,
                aspectOf = { 0.7 },
                heightOf = { 0 },
            )
        assertEquals(574, StripLayout.slot(geometry, 0))
        close(574.0, geometry.offsetForPage(1))
        close(1148.0, geometry.offsetForPage(2))
    }

    @Test
    fun `pages meet on whole pixels`() {
        val geometry =
            StripLayout.geometry(
                rows = rows(4, withEnd = false),
                columnWidthPx = 403,
                gapPx = 0,
                aspectOf = { 0.7 },
                heightOf = { 0 },
            )
        for (i in 0 until geometry.pageCount) {
            val top = geometry.offsetForPage(i)
            assertEquals(Math.round(top).toDouble(), top, "page $i")
        }
    }

    @Test
    fun `the gap follows every row`() {
        val geometry =
            StripLayout.geometry(
                rows = rows(2, withEnd = false),
                columnWidthPx = 100,
                gapPx = 10,
                aspectOf = { 1.0 },
                heightOf = { 0 },
            )
        assertEquals(110, StripLayout.slot(geometry, 0))
        close(220.0, geometry.totalExtent)
    }

    @Test
    fun `an unknown page takes the mean of the known ones and the end block is kept out of it`() {
        val all = rows(3)
        val geometry =
            StripLayout.geometry(
                rows = all,
                columnWidthPx = 100,
                gapPx = 0,
                aspectOf = { row -> if (row.page == 0) 0.5 else null },
                heightOf = { 1 },
            )
        assertEquals(200, StripLayout.slot(geometry, 0))
        assertEquals(200, StripLayout.slot(geometry, 1))
        assertEquals(200, StripLayout.slot(geometry, 2))
        assertEquals(1, StripLayout.slot(geometry, 3))
    }

    @Test
    fun `with nothing known a page takes the ordinary page aspect`() {
        val geometry =
            StripLayout.geometry(
                rows = rows(2, withEnd = false),
                columnWidthPx = 70,
                gapPx = 0,
                aspectOf = { null },
                heightOf = { 0 },
            )
        assertEquals(100, StripLayout.slot(geometry, 0))
    }

    @Test
    fun `the divider and the end block keep the height they were measured at`() {
        val book = ComicFixtures.book(ComicFixtures.chapter("a", 1), ComicFixtures.chapter("b", 1))
        val all = StripRows.of(book, ComicReaderSettings())
        val geometry =
            StripLayout.geometry(
                rows = all,
                columnWidthPx = 100,
                gapPx = 0,
                aspectOf = { 1.0 },
                heightOf = { row -> if (row is StripRow.Divider) 96 else 240 },
            )
        assertEquals(100, StripLayout.slot(geometry, 0))
        assertEquals(96, StripLayout.slot(geometry, 1))
        assertEquals(240, StripLayout.slot(geometry, 3))
    }

    @Test
    fun `a row out of range takes nothing`() {
        val geometry = StripLayout.geometry(rows(1), 100, 0, { 1.0 }, { 10 })
        assertEquals(0, StripLayout.slot(geometry, 9))
    }

    @Test
    fun `the chapter tops are the offsets of their first rows`() {
        val all = StripRows.of(ComicFixtures.book(ComicFixtures.chapter("a", 2), ComicFixtures.chapter("b", 2)), ComicReaderSettings())
        val geometry = StripLayout.geometry(all, 100, 0, { 1.0 }, { 50 })
        assertEquals(listOf(0.0, 250.0), StripLayout.chapterTops(all, geometry))
    }

    @Test
    fun `an unmeasured page has no aspect`() {
        assertNull(StripLayout.effectiveAspect(PageFit.FitWidth, null, 400, rotated = false))
        assertNull(StripLayout.effectiveAspect(PageFit.FitWidth, PageDims(0, 100), 400, rotated = false))
    }

    @Test
    fun `a page is laid out at its own aspect`() {
        close(0.5, assertNotNull(StripLayout.effectiveAspect(PageFit.FitWidth, PageDims(900, 1800), 400, rotated = false)))
    }

    @Test
    fun `a turned page is as tall as it is wide`() {
        // Turned a quarter, a 1600 by 1000 page is 1000 wide and 1600 tall: the row is 1.6 times the column.
        close(1000.0 / 1600.0, assertNotNull(StripLayout.effectiveAspect(PageFit.FitWidth, PageDims(1600, 1000), 400, rotated = true)))
    }

    @Test
    fun `Original Size is as tall as the picture is in pixels`() {
        close(400.0 / 2000.0, assertNotNull(StripLayout.effectiveAspect(PageFit.None, PageDims(900, 2000), 400, rotated = false)))
    }
}
