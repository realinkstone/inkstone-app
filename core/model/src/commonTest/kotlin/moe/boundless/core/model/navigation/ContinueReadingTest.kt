package moe.boundless.core.model.navigation

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.row
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The `continueReadingTarget`, `continueReadingEntries` and `updatedLibraryItems` cases of the Flutter tests. */
class ContinueReadingTest {
    private fun record(
        id: String,
        chapter: String = "c1",
        source: String = "demo",
    ) = HistoryRecord(
        series = SeriesRef(source, id),
        chapterId = chapter,
        sourceLabel = "Demo",
        title = "Title $id",
        chapterLabel = "Chapter 4",
        chapterIndex = 3,
        chapterNumber = 4.0,
        progressFraction = 0.0,
        timeReadMs = 0L,
        isNovel = false,
        timestampEpochMillis = 0L,
        updatedAtEpochMillis = 0L,
        coverUrl = null,
    )

    private fun ids(records: List<HistoryRecord>): List<String> = records.map { it.series.mangaId }

    private fun target(
        records: List<HistoryRecord>,
        incognito: Boolean = false,
        hours: Boolean = true,
        hidden: (HistoryRecord) -> Boolean = { false },
    ): HistoryRecord? = ContinueReading.target(records, incognito, hours, hidden)

    private fun entries(
        records: List<HistoryRecord>,
        incognito: Boolean = false,
        hours: Boolean = true,
        limit: Int = 5,
        hidden: (HistoryRecord) -> Boolean = { false },
    ): List<String> = ids(ContinueReading.entries(records, incognito, hours, limit, hidden))

    @Test
    fun `the target is the newest record`() {
        assertEquals("b", target(listOf(record("b"), record("a")))?.series?.mangaId)
    }

    @Test
    fun `the target is nothing for an empty history`() {
        assertNull(target(emptyList()))
    }

    @Test
    fun `the target is nothing in incognito or outside reading hours`() {
        val records = listOf(record("a"))

        assertNull(target(records, incognito = true))
        assertNull(target(records, hours = false))
    }

    @Test
    fun `the target skips hidden records and is nothing when all are hidden`() {
        val records = listOf(record("c"), record("b"), record("a"))

        assertEquals("a", target(records, hidden = { it.series.mangaId != "a" })?.series?.mangaId)
        assertNull(target(records, hidden = { true }))
    }

    @Test
    fun `entries list the newest record per title`() {
        assertEquals(listOf("b", "a"), entries(listOf(record("b", "c2"), record("a"), record("b", "c1"))))
    }

    @Test
    fun `two titles of one name from two sources stay two entries`() {
        val records = listOf(record("a", source = "one"), record("a", source = "two"))

        assertEquals(2, entries(records).size)
    }

    @Test
    fun `entries are empty while incognito or outside reading hours`() {
        val records = listOf(record("a"))

        assertEquals(emptyList(), entries(records, incognito = true))
        assertEquals(emptyList(), entries(records, hours = false))
    }

    @Test
    fun `entries leave hidden titles out and fill the slot with the next`() {
        val records = listOf(record("c"), record("b"), record("a"))

        assertEquals(listOf("b", "a"), entries(records, hidden = { it.series.mangaId == "c" }))
        assertEquals(emptyList(), entries(records, hidden = { true }))
    }

    @Test
    fun `entries stop at the limit`() {
        assertEquals(listOf("c", "b"), entries(listOf(record("c"), record("b"), record("a")), limit = 2))
        assertEquals(emptyList(), entries(listOf(record("a")), limit = 0))
    }

    @Test
    fun `a long history is read only as far as the limit needs`() {
        val records = List(1000) { record("t$it") }
        var asked = 0

        entries(records) {
            asked += 1
            false
        }

        assertEquals(5, asked)
    }

    @Test
    fun `updated titles keep those with new chapters and put the most first`() {
        val rows: List<LibraryRow> = listOf(row("none"), row("two", newCount = 2), row("nine", newCount = 9))

        assertEquals(listOf("nine", "two"), ContinueReading.updatedTitles(rows).map { it.series.mangaId })
    }

    @Test
    fun `updated titles stop at the limit and keep the given order for ties`() {
        val rows = List(4) { row("t${it + 1}", newCount = 3) }

        assertEquals(3, ContinueReading.updatedTitles(rows, limit = 3).size)
        assertEquals(listOf("t1", "t2"), ContinueReading.updatedTitles(rows, limit = 2).map { it.series.mangaId })
        assertEquals(emptyList(), ContinueReading.updatedTitles(rows, limit = -1))
    }
}
