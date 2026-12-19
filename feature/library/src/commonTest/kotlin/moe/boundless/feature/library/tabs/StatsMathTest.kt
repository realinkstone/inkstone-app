package moe.boundless.feature.library.tabs

import kotlinx.datetime.TimeZone
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.AccountStreak
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.StatisticsPeriod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The numbers of the Stats tab and the day arithmetic under them. */
class StatsMathTest {
    private val day = 24L * 60 * 60 * 1000
    private val minute = 60_000L

    // A Wednesday at noon.
    private val now = 1_792_584_000_000L
    private val zone = TimeZone.UTC

    private fun record(
        id: String,
        agoDays: Int,
        minutes: Int,
        novel: Boolean = false,
        series: String = id,
    ) = HistoryRecord(
        series = SeriesRef("ext", series),
        chapterId = id,
        sourceLabel = "Ext",
        title = "Title $series",
        chapterLabel = "Ch $id",
        chapterIndex = 0,
        chapterNumber = null,
        progressFraction = 1.0,
        timeReadMs = minutes * minute,
        isNovel = novel,
        timestampEpochMillis = now - agoDays * day,
        updatedAtEpochMillis = now - agoDays * day,
        coverUrl = null,
    )

    private fun stats(
        records: List<HistoryRecord>,
        total: Long = 0L,
    ) = StatsMath.compute(records, total, titlesInLibrary = 7, nowEpochMillis = now, zone = zone)

    @Test
    fun `the account's streak replaces the one counted from this device`() {
        val today = ReadingDays.dayOf(now, zone)
        val records = listOf(record("a", agoDays = 0, minutes = 5), record("b", agoDays = 1, minutes = 5))

        val shown =
            StatsMath.compute(
                records,
                0L,
                7,
                now,
                zone,
                account = AccountStreak(current = 36, longest = 60, lastReadEpochDay = today),
            )

        assertEquals(36, shown.streakDays)
        assertEquals(60, shown.longestStreakDays)
    }

    @Test
    fun `a streak counts the days in a row up to today`() {
        val today = ReadingDays.dayOf(now, zone)

        assertEquals(3, ReadingDays.streak(setOf(today, today - 1, today - 2, today - 5), today))
    }

    @Test
    fun `a streak that reached yesterday is still alive today`() {
        val today = ReadingDays.dayOf(now, zone)

        assertEquals(2, ReadingDays.streak(setOf(today - 1, today - 2), today))
        assertEquals(0, ReadingDays.streak(setOf(today - 2, today - 3), today))
    }

    @Test
    fun `the longest streak is found anywhere in the history`() {
        assertEquals(4, ReadingDays.longestStreak(setOf(1, 2, 3, 4, 10, 11, 20)))
        assertEquals(0, ReadingDays.longestStreak(emptySet()))
    }

    @Test
    fun `time is added up per day and per week`() {
        val result = stats(listOf(record("a", 0, 30), record("b", 1, 20), record("c", 9, 45)))

        assertEquals(50 * minute, result.thisWeekMs)
        assertEquals(45 * minute, result.lastWeekMs)
        assertEquals(14, result.lastDays.size)
        assertTrue(result.lastDays.last().isToday)
    }

    @Test
    fun `the total is never less than the history it is made of`() {
        val result = stats(listOf(record("a", 0, 30)), total = 5 * minute)

        assertEquals(30 * minute, result.totalTimeReadMs)
        assertEquals(500 * minute, stats(listOf(record("a", 0, 30)), total = 500 * minute).totalTimeReadMs)
    }

    @Test
    fun `the top titles are named by the time spent most first and capped`() {
        val records = (1..8).map { record("c$it", 0, it * 10, series = "s$it") } + record("extra", 1, 25, series = "s8")

        val top = stats(records).topTitles

        assertEquals(5, top.size)
        assertEquals("s8", top.first().series.mangaId)
        assertEquals((80 + 25) * minute, top.first().timeReadMs)
    }

    @Test
    fun `comics and novels are split`() {
        val result = stats(listOf(record("a", 0, 30), record("b", 0, 12, novel = true)))

        assertEquals(30 * minute, result.comicsMs)
        assertEquals(12 * minute, result.novelsMs)
    }

    @Test
    fun `the busiest weekday and the average day come from the days read`() {
        val result = stats(listOf(record("a", 0, 60), record("b", 7, 30), record("c", 1, 10)))

        // Wednesday twice, Tuesday once.
        assertEquals(3, result.busiestWeekday)
        assertEquals(3, result.daysRead)
        assertEquals(100 * minute / 3, result.averageMsPerReadingDay)
    }

    @Test
    fun `a day with a chapter opened is a day read even when no time was recorded`() {
        // Rows brought in from another app carry no reading time, but they are days the reader read.
        val result = stats(listOf(record("a", 0, 30), record("b", 1, 0), record("c", 2, 0), record("d", 4, 20)))

        assertEquals(4, result.daysRead)
        assertEquals(3, result.streakDays)
        assertEquals(3, result.longestStreakDays)
        // The average is over the days that have time in them.
        assertEquals(50 * minute / 2, result.averageMsPerReadingDay)
    }

    @Test
    fun `an empty history is all zeros and names no weekday`() {
        val result = stats(emptyList())

        assertTrue(result.isLoaded)
        assertEquals(0, result.chaptersRead)
        assertEquals(0, result.streakDays)
        assertNull(result.busiestWeekday)
        assertEquals(7, result.titlesInLibrary)
    }

    @Test
    fun `a title the content rules hide is not named but its time still counts`() {
        val records = listOf(record("a", 0, 30, series = "hidden"), record("b", 0, 10, series = "shown"))

        val result =
            StatsMath.compute(records, 0L, 2, now, zone, isVisible = { series, _ -> series.mangaId != "hidden" })

        assertEquals(listOf("shown"), result.topTitles.map { it.series.mangaId })
        assertEquals(40 * minute, result.totalTimeReadMs)
    }

    // The Period, the Type and the time of day

    private fun scoped(
        records: List<HistoryRecord>,
        period: StatisticsPeriod = StatisticsPeriod.AllTime,
        kind: LibraryContentType = LibraryContentType.All,
        total: Long = 0L,
    ) = StatsMath.compute(records, total, titlesInLibrary = 7, nowEpochMillis = now, zone = zone, period = period, kind = kind)

    @Test
    fun `the period counts the days it covers including today`() {
        val records =
            listOf(
                record("today", agoDays = 0, minutes = 10),
                record("edge", agoDays = 6, minutes = 20),
                record("out", agoDays = 7, minutes = 40),
                record("old", agoDays = 60, minutes = 80),
            )

        assertEquals(30 * minute, scoped(records, StatisticsPeriod.Week).totalTimeReadMs)
        assertEquals(2, scoped(records, StatisticsPeriod.Week).chaptersRead)
        assertEquals(70 * minute, scoped(records, StatisticsPeriod.Month).totalTimeReadMs)
        assertEquals(150 * minute, scoped(records, StatisticsPeriod.ThreeMonths).totalTimeReadMs)
        assertEquals(150 * minute, scoped(records, StatisticsPeriod.AllTime).totalTimeReadMs)
    }

    @Test
    fun `the banked total only belongs to all time and all titles`() {
        val records = listOf(record("a", agoDays = 0, minutes = 10))

        assertEquals(500 * minute, scoped(records, StatisticsPeriod.AllTime, total = 500 * minute).totalTimeReadMs)
        assertEquals(10 * minute, scoped(records, StatisticsPeriod.Week, total = 500 * minute).totalTimeReadMs)
        assertEquals(10 * minute, scoped(records, StatisticsPeriod.AllTime, LibraryContentType.Comics, 500 * minute).totalTimeReadMs)
    }

    @Test
    fun `the type keeps comics or novels in every figure`() {
        val records =
            listOf(
                record("c", agoDays = 0, minutes = 10, series = "comic"),
                record("n", agoDays = 0, minutes = 30, novel = true, series = "novel"),
            )

        val comics = scoped(records, kind = LibraryContentType.Comics)
        val novels = scoped(records, kind = LibraryContentType.Novels)

        assertEquals(10 * minute, comics.totalTimeReadMs)
        assertEquals(listOf("comic"), comics.topTitles.map { it.series.mangaId })
        assertEquals(0L, comics.novelsMs)
        assertEquals(30 * minute, novels.totalTimeReadMs)
        assertEquals(listOf("novel"), novels.topTitles.map { it.series.mangaId })
        assertEquals(40 * minute, scoped(records).totalTimeReadMs)
    }

    @Test
    fun `most read follows the period and the streak keeps its own window`() {
        val records =
            listOf(
                record("a", agoDays = 0, minutes = 5, series = "recent"),
                record("b", agoDays = 20, minutes = 90, series = "older"),
                record("c", agoDays = 1, minutes = 5, series = "recent"),
            )

        assertEquals(listOf("recent"), scoped(records, StatisticsPeriod.Week).topTitles.map { it.series.mangaId })
        assertEquals(listOf("older", "recent"), scoped(records, StatisticsPeriod.Month).topTitles.map { it.series.mangaId })
        assertEquals(2, scoped(records, StatisticsPeriod.Week).streakDays)
    }

    @Test
    fun `the time of day adds the time of each chapter to the hour it was read`() {
        // The base time is noon, so a record 2 hours earlier than noon is 10:00 and one half a day earlier is midnight.
        val at10 = record("a", agoDays = 0, minutes = 15).copy(timestampEpochMillis = now - 2 * 60 * minute)
        val at10b = record("b", agoDays = 3, minutes = 5).copy(timestampEpochMillis = now - 3 * day - 2 * 60 * minute)
        val atMidnight = record("c", agoDays = 0, minutes = 40).copy(timestampEpochMillis = now - 12 * 60 * minute)

        val shown = scoped(listOf(at10, at10b, atMidnight))

        assertEquals(24, shown.timeOfDayMs.size)
        assertEquals(20 * minute, shown.timeOfDayMs[10])
        assertEquals(40 * minute, shown.timeOfDayMs[0])
        assertEquals(0L, shown.timeOfDayMs[12])
        assertEquals(0, shown.busiestHour)
    }

    @Test
    fun `a history with no time has no busiest hour`() {
        val shown = scoped(listOf(record("a", agoDays = 0, minutes = 0)))

        assertNull(shown.busiestHour)
        assertTrue(shown.timeOfDayMs.all { it == 0L })
    }

    @Test
    fun `the stats carry a year grid of the days read`() {
        val state = stats(listOf(record("a", agoDays = 0, minutes = 10), record("b", agoDays = 3, minutes = 5)))
        assertEquals(2, state.year.daysRead)
    }
}
