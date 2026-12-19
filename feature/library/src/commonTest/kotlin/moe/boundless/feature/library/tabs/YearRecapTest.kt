package moe.boundless.feature.library.tabs

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The figures of the Year in Boundless story. */
class YearRecapTest {
    private val zone = TimeZone.UTC
    private val minute = 60_000L

    private fun at(
        month: Int,
        day: Int,
        hour: Int = 12,
        year: Int = 2026,
    ): Long = LocalDateTime(year, month, day, hour, 0).toInstant(zone).toEpochMilliseconds()

    private fun record(
        series: String,
        whenMs: Long,
        minutes: Int,
        novel: Boolean = false,
        chapter: String = "$series-$whenMs",
    ) = HistoryRecord(
        series = SeriesRef("ext", series),
        chapterId = chapter,
        sourceLabel = "Ext",
        title = "Title $series",
        chapterLabel = chapter,
        chapterIndex = 0,
        chapterNumber = null,
        progressFraction = 1.0,
        timeReadMs = minutes * minute,
        isNovel = novel,
        timestampEpochMillis = whenMs,
        updatedAtEpochMillis = whenMs,
        coverUrl = null,
    )

    private val december = at(12, 3)

    private fun recap(
        records: List<HistoryRecord>,
        now: Long = december,
        year: Int = 2026,
        visible: (SeriesRef, HistoryRecord) -> Boolean = { _, _ -> true },
    ) = YearRecapMath.compute(records, year, now, zone, visible)

    @Test
    fun `only the year is counted`() {
        val shown =
            recap(
                listOf(
                    record("a", at(3, 1), 30),
                    record("a", at(3, 2), 30),
                    record("b", at(12, 31, year = 2025), 500),
                    record("c", at(1, 1, year = 2027), 500),
                ),
            )

        assertEquals(2, shown.chaptersRead)
        assertEquals(1, shown.titlesRead)
        assertEquals(60 * minute, shown.totalTimeMs)
        assertEquals(2, shown.daysRead)
    }

    @Test
    fun `the first and the last day of the year belong to it`() {
        val shown = recap(listOf(record("a", at(1, 1, hour = 0), 10), record("b", at(12, 31, hour = 23), 10)))

        assertEquals(2, shown.chaptersRead)
    }

    @Test
    fun `the busiest month weekday and hour are named`() {
        val shown =
            recap(
                listOf(
                    record("a", at(2, 10, hour = 23), 20),
                    record("a", at(7, 4, hour = 21), 90),
                    record("b", at(7, 5, hour = 21), 10),
                ),
            )

        assertEquals(7, shown.busiestMonth)
        assertEquals(21, shown.busiestHour)
        assertEquals(90 * minute + 10 * minute, shown.monthsMs[6])
        assertEquals(12, shown.monthsMs.size)
    }

    @Test
    fun `the top titles are by time with their chapters at most five`() {
        val records =
            (1..7).flatMap { n ->
                (1..n).map { c -> record("t$n", at(5, c), 10 * n, chapter = "t$n-$c") }
            }

        val shown = recap(records)

        assertEquals(5, shown.topTitles.size)
        assertEquals(
            "t7",
            shown.topTitles
                .first()
                .series.mangaId,
        )
        assertEquals(7, shown.topTitles.first().chapters)
        assertEquals(listOf("t7", "t6", "t5", "t4", "t3"), shown.topTitles.map { it.series.mangaId })
    }

    @Test
    fun `a title the content rules hide is not counted anywhere`() {
        val shown =
            recap(
                listOf(record("shown", at(4, 1), 10), record("hidden", at(4, 2), 500)),
                visible = { series, _ -> series.mangaId != "hidden" },
            )

        assertEquals(1, shown.titlesRead)
        assertEquals(10 * minute, shown.totalTimeMs)
        assertEquals(listOf("shown"), shown.topTitles.map { it.series.mangaId })
    }

    @Test
    fun `comics and novels are told apart`() {
        val shown = recap(listOf(record("a", at(4, 1), 10), record("b", at(4, 2), 25, novel = true)))

        assertEquals(10 * minute, shown.comicsMs)
        assertEquals(25 * minute, shown.novelsMs)
    }

    @Test
    fun `the longest run is within the year and a gap breaks it`() {
        val shown =
            recap(
                listOf(
                    record("a", at(12, 31, year = 2025), 5),
                    record("a", at(1, 1), 5),
                    record("a", at(1, 2), 5),
                    record("a", at(1, 4), 5),
                    record("a", at(1, 5), 5),
                    record("a", at(1, 6), 5),
                ),
            )

        assertEquals(3, shown.longestStreakDays)
        assertEquals(5, shown.daysRead)
    }

    @Test
    fun `the best day is the one with the most time`() {
        val shown = recap(listOf(record("a", at(6, 1), 10), record("a", at(6, 9), 70), record("b", at(6, 9, hour = 15), 20)))

        assertEquals(LocalDate(2026, 6, 9).toEpochDays().toInt(), shown.bestDay)
        assertEquals(90 * minute, shown.bestDayMs)
    }

    @Test
    fun `a year with no reading is empty`() {
        val shown = recap(listOf(record("a", at(12, 31, year = 2025), 5)))

        assertFalse(shown.hasData)
        assertEquals(0, shown.chaptersRead)
        assertNull(shown.busiestMonth)
        assertNull(shown.topTitle)
    }

    @Test
    fun `it is the season in December and January and after the year not before`() {
        val records = listOf(record("a", at(3, 1), 10))

        assertTrue(recap(records, now = at(12, 3)).isSeason)
        assertTrue(recap(records, now = at(1, 10, year = 2027)).isSeason)
        assertTrue(recap(records, now = at(6, 1, year = 2027)).isSeason)
        assertFalse(recap(records, now = at(10, 20)).isSeason)
    }

    @Test
    fun `the year to recap is the one that just ended through January`() {
        assertEquals(2026, YearRecapMath.yearFor(at(12, 3), zone))
        assertEquals(2026, YearRecapMath.yearFor(at(1, 15, year = 2027), zone))
        assertEquals(2027, YearRecapMath.yearFor(at(2, 1, year = 2027), zone))
    }

    @Test
    fun `the persona follows the first rule that holds`() {
        val hour = 60L * minute
        assertEquals(RecapPersona.Streaker, YearRecapMath.personaOf(40, 3 * hour, 23, 6))
        assertEquals(RecapPersona.Marathoner, YearRecapMath.personaOf(5, 2 * hour, 23, 6))
        assertEquals(RecapPersona.NightOwl, YearRecapMath.personaOf(5, hour, 23, 6))
        assertEquals(RecapPersona.NightOwl, YearRecapMath.personaOf(5, hour, 2, 6))
        assertEquals(RecapPersona.EarlyBird, YearRecapMath.personaOf(5, hour, 7, 6))
        assertEquals(RecapPersona.WeekendReader, YearRecapMath.personaOf(5, hour, 14, 7))
        assertEquals(RecapPersona.Steady, YearRecapMath.personaOf(5, hour, 14, 3))
        assertEquals(RecapPersona.Steady, YearRecapMath.personaOf(0, 0L, null, null))
    }

    @Test
    fun `the grid covers the year and counts the days read`() {
        val shown = recap(listOf(record("a", at(3, 1), 10), record("a", at(3, 2), 30)))

        assertEquals(YearGrid.WEEKS, shown.grid.weeks.size)
        assertEquals(2, shown.grid.daysRead)
    }

    @Test
    fun `the Stats figures carry the recap of the year`() {
        val stats =
            StatsMath.compute(
                listOf(record("a", at(3, 1), 30)),
                totalTimeReadMs = 0L,
                titlesInLibrary = 1,
                nowEpochMillis = december,
                zone = zone,
            )

        assertEquals(2026, stats.recap.year)
        assertTrue(stats.recap.hasData)
        assertTrue(stats.recap.isSeason)
    }
}
