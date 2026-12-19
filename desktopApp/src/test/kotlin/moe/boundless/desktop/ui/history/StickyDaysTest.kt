package moe.boundless.desktop.ui.history

import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class StickyDaysTest {
    private fun row(key: String) =
        HistoryRow(
            key = key,
            series = SeriesRef("a", key),
            title = "Title $key",
            sourceLabel = "Source",
            cover = null,
            chapterId = "c1",
            chapterLabel = "Chapter 1",
            timestampEpochMillis = 1_000L,
            progressPermille = 100,
            isNovel = false,
            inLibrary = false,
            otherChapterCount = 0,
            expanded = false,
            coverBlurred = false,
        )

    // Cells: 0 header Today, 1 and 2 rows, 3 header Yesterday, 4 row, 5 header This week, 6 7 8 rows.
    private val items =
        HistoryItems.of(
            listOf(
                HistorySection(RecencyBucket.Today, listOf(row("1"), row("2"))),
                HistorySection(RecencyBucket.Yesterday, listOf(row("3"))),
                HistorySection(RecencyBucket.ThisWeek, listOf(row("4"), row("5"), row("6"))),
            ),
        )

    @Test
    fun `the headers are found by their cell position`() {
        assertContentEquals(intArrayOf(0, 3, 5), StickyDays.positions(items))
    }

    @Test
    fun `each day counts its own titles`() {
        assertEquals(listOf(2, 1, 3), StickyDays.counts(items).values.toList())
    }

    @Test
    fun `a day pins once its header has gone off the top`() {
        val headers = StickyDays.positions(items)
        assertEquals(-1, StickyDays.pinned(headers, 0))
        assertEquals(0, StickyDays.pinned(headers, 1))
        assertEquals(0, StickyDays.pinned(headers, 2))
        assertEquals(-1, StickyDays.pinned(headers, 3))
        assertEquals(1, StickyDays.pinned(headers, 4))
        assertEquals(2, StickyDays.pinned(headers, 7))
    }

    @Test
    fun `the next header lifts the pinned day only while it is close`() {
        assertEquals(0f, StickyDays.push(nextTopPx = 300f, heightPx = 68f))
        assertEquals(-18f, StickyDays.push(nextTopPx = 50f, heightPx = 68f))
        assertEquals(-68f, StickyDays.push(nextTopPx = 0f, heightPx = 68f))
    }
}
