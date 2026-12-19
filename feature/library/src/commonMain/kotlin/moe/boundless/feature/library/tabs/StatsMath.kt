package moe.boundless.feature.library.tabs

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.AccountStreak
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.core.model.library.StreakMerge
import kotlin.time.Instant

/** The numbers of the Stats tab, worked out from the history alone. Pure, so each is tested without a screen. */
internal object StatsMath {
    private const val WEEK = 7
    private const val DAYS_SHOWN = 14
    private const val TOP = 5
    private const val HOURS = 24

    fun compute(
        records: List<HistoryRecord>,
        totalTimeReadMs: Long,
        titlesInLibrary: Int,
        nowEpochMillis: Long,
        zone: TimeZone,
        isVisible: (SeriesRef, HistoryRecord) -> Boolean = { _, _ -> true },
        account: AccountStreak? = null,
        period: StatisticsPeriod = StatisticsPeriod.AllTime,
        kind: LibraryContentType = LibraryContentType.All,
        hours: Map<Long, Long> = emptyMap(),
    ): StatsUiState {
        val today = ReadingDays.dayOf(nowEpochMillis, zone)
        // The Type picks the titles for every figure. The Period then narrows the figures about how much was read; the streaks and the
        // bars of the last days are windows of their own.
        val ofKind = records.filter { matches(kind, it) }
        val inPeriod =
            period.days?.let { days -> ofKind.filter { ReadingDays.dayOf(it.timestampEpochMillis, zone) > today - days } } ?: ofKind
        // The hours kept are not split by kind, so they stand in for the rows only when every kind is shown.
        val useHours = kind == LibraryContentType.All && hours.isNotEmpty()
        val perDayOfKind = if (useHours) ReadingDays.perDayWithHours(ofKind, hours, zone) else ReadingDays.perDay(ofKind, zone)
        val perDay =
            if (useHours) {
                period.days?.let { days ->
                    perDayOfKind.filterKeys { it > today - days }
                } ?: perDayOfKind
            } else {
                ReadingDays.perDay(inPeriod, zone)
            }
        // A day with a chapter opened is a day read, whether or not its time was recorded: rows brought in from another app have none.
        val streakDays = perDayOfKind.keys
        val timedDays = perDay.count { it.value > 0L }
        val lastDays = ReadingDays.lastDays(perDayOfKind, today, DAYS_SHOWN)
        val thisWeek = lastDays.takeLast(WEEK).sumOf { it.readMs }
        val before = (WEEK until 2 * WEEK).sumOf { perDayOfKind[today - it] ?: 0L }
        val timeByTitle = HashMap<SeriesRef, Long>()
        val latest = HashMap<SeriesRef, HistoryRecord>()
        for (record in inPeriod) {
            timeByTitle[record.series] = (timeByTitle[record.series] ?: 0L) + record.timeReadMs.coerceAtLeast(0L)
            val seen = latest[record.series]
            if (seen == null || record.timestampEpochMillis > seen.timestampEpochMillis) latest[record.series] = record
        }
        val top =
            timeByTitle.entries
                .filter { it.value > 0L }
                .sortedByDescending { it.value }
                .mapNotNull { (series, ms) ->
                    latest[series]?.takeIf { isVisible(series, it) }?.let { TopTitle(series, it.title, it.coverUrl, null, ms) }
                }.take(TOP)
        val comics = inPeriod.filterNot { it.isNovel }.sumOf { it.timeReadMs.coerceAtLeast(0L) }
        val novels = inPeriod.filter { it.isNovel }.sumOf { it.timeReadMs.coerceAtLeast(0L) }
        val byHour = timeOfDay(inPeriod, zone)
        val allTimeAllKinds = period == StatisticsPeriod.AllTime && kind == LibraryContentType.All
        return StatsUiState(
            isLoaded = true,
            hasHistory = records.isNotEmpty() || totalTimeReadMs > 0L,
            // The banked time of rows the history no longer holds only belongs to the whole of it.
            totalTimeReadMs = if (allTimeAllKinds) maxOf(totalTimeReadMs, comics + novels) else comics + novels,
            titlesInLibrary = titlesInLibrary,
            chaptersRead = inPeriod.size,
            streakDays = StreakMerge.current(ReadingDays.streak(streakDays, today), today in streakDays, account, today),
            longestStreakDays = StreakMerge.longest(ReadingDays.longestStreak(streakDays), account),
            daysRead = perDay.size,
            lastDays = lastDays,
            year = YearGrid.build(perDayOfKind, today),
            recap =
                YearRecapMath.compute(
                    records = records,
                    year = YearRecapMath.yearFor(nowEpochMillis, zone),
                    nowEpochMillis = nowEpochMillis,
                    zone = zone,
                    isVisible = isVisible,
                ),
            thisWeekMs = thisWeek,
            lastWeekMs = before,
            busiestWeekday = ReadingDays.busiestWeekday(perDay),
            averageMsPerReadingDay = if (timedDays == 0) 0L else perDay.values.sum() / timedDays,
            topTitles = top,
            comicsMs = comics,
            novelsMs = novels,
            period = period,
            contentKind = kind,
            timeOfDayMs = byHour,
            busiestHour =
                byHour
                    .withIndex()
                    .maxByOrNull { it.value }
                    ?.takeIf { it.value > 0L }
                    ?.index,
        )
    }

    /** The time read in each hour of the day (0 to 23, in [zone]), by the hour each chapter was last read. */
    fun timeOfDay(
        records: List<HistoryRecord>,
        zone: TimeZone,
    ): List<Long> {
        val hours = LongArray(HOURS)
        for (record in records) {
            val hour = Instant.fromEpochMilliseconds(record.timestampEpochMillis).toLocalDateTime(zone).hour
            hours[hour] += record.timeReadMs.coerceAtLeast(0L)
        }
        return hours.toList()
    }

    private fun matches(
        kind: LibraryContentType,
        record: HistoryRecord,
    ): Boolean =
        when (kind) {
            LibraryContentType.All -> true
            LibraryContentType.Comics -> !record.isNovel
            LibraryContentType.Novels -> record.isNovel
        }
}
