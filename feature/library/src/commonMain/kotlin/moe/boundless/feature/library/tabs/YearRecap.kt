package moe.boundless.feature.library.tabs

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import kotlin.time.Instant

/** A title of the year, with the time the reader gave it and how many of its chapters. */
public data class RecapTitle(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val timeReadMs: Long,
    val chapters: Int,
)

/** What kind of reader the year says: one word for the share card. Decided by [YearRecapMath.personaOf], in this order. */
public enum class RecapPersona {
    /** A run of a month or more. */
    Streaker,

    /** Long days: two hours or more on a day read. */
    Marathoner,

    /** Mostly after ten at night, to four. */
    NightOwl,

    /** Mostly from five to ten in the morning. */
    EarlyBird,

    /** Saturdays and Sundays. */
    WeekendReader,

    /** None of those: a steady reader. */
    Steady,
}

/** A year of reading, the figures of the "Year in Boundless" story. Every figure comes from the history; none is made up. */
public data class YearRecap(
    val year: Int,
    /** Whether the year has any chapter read. False shows no story, only a note. */
    val hasData: Boolean = false,
    /** The year is over or it is December or January: the recap is announced on the Stats tab. Else it reads "so far". */
    val isSeason: Boolean = false,
    val totalTimeMs: Long = 0L,
    val chaptersRead: Int = 0,
    /** Distinct titles with a chapter read in the year. */
    val titlesRead: Int = 0,
    val daysRead: Int = 0,
    /** The longest run of days in a row within the year. */
    val longestStreakDays: Int = 0,
    /** Time read in each month, January first: twelve values. */
    val monthsMs: List<Long> = List(MONTHS) { 0L },
    /** The month (1 to 12) with the most time, or null when no time was recorded. */
    val busiestMonth: Int? = null,
    /** The weekday (1 Monday to 7 Sunday) with the most time. */
    val busiestWeekday: Int? = null,
    /** The hour (0 to 23) with the most time. */
    val busiestHour: Int? = null,
    /** The day (epoch day, in the reader's zone) with the most time, and how much. */
    val bestDay: Int? = null,
    val bestDayMs: Long = 0L,
    val comicsMs: Long = 0L,
    val novelsMs: Long = 0L,
    /** The five titles with the most time, most first. */
    val topTitles: List<RecapTitle> = emptyList(),
    /** The year as weeks of days, Monday first, for the grid on the story. */
    val grid: YearHeat = YearHeat(),
    val persona: RecapPersona = RecapPersona.Steady,
) {
    /** The title that took the most time, or null. */
    val topTitle: RecapTitle? get() = topTitles.firstOrNull()

    public companion object {
        public const val MONTHS: Int = 12
    }
}

/** The numbers of the Year in Boundless story, worked out from the history alone. Pure, so each is tested without a screen. */
internal object YearRecapMath {
    private const val TOP = 5
    private const val HOURS = 24
    private const val STREAKER_DAYS = 30
    private const val MARATHON_MS = 2L * 60 * 60 * 1000
    private const val NIGHT_FROM = 22
    private const val NIGHT_TO = 4
    private const val EARLY_FROM = 5
    private const val EARLY_TO = 9
    private const val SATURDAY = 6
    private const val DECEMBER = 12

    /** The year to recap at [nowEpochMillis]: this year, and in January still the one that just ended. */
    fun yearFor(
        nowEpochMillis: Long,
        zone: TimeZone,
    ): Int {
        val date = Instant.fromEpochMilliseconds(nowEpochMillis).toLocalDateTime(zone).date
        return if (date.month.ordinal == 0) date.year - 1 else date.year
    }

    fun compute(
        records: List<HistoryRecord>,
        year: Int,
        nowEpochMillis: Long,
        zone: TimeZone,
        isVisible: (SeriesRef, HistoryRecord) -> Boolean = { _, _ -> true },
    ): YearRecap {
        val today = ReadingDays.dayOf(nowEpochMillis, zone)
        val first = LocalDate(year, 1, 1).toEpochDays().toInt()
        val last = LocalDate(year, DECEMBER, 31).toEpochDays().toInt()
        val inYear =
            records.filter {
                val day = ReadingDays.dayOf(it.timestampEpochMillis, zone)
                day in first..last && isVisible(it.series, it)
            }
        val nowMonth =
            Instant
                .fromEpochMilliseconds(nowEpochMillis)
                .toLocalDateTime(zone)
                .date.month.ordinal + 1
        val season = today > last || (year == yearFor(nowEpochMillis, zone) && (nowMonth == DECEMBER || nowMonth == 1))
        if (inYear.isEmpty()) return YearRecap(year = year, isSeason = season)

        val perDay = ReadingDays.perDay(inYear, zone)
        val days = perDay.keys
        val months = LongArray(YearRecap.MONTHS)
        val byHour = LongArray(HOURS)
        var comics = 0L
        var novels = 0L
        val timeByTitle = HashMap<SeriesRef, Long>()
        val chaptersByTitle = HashMap<SeriesRef, Int>()
        val latest = HashMap<SeriesRef, HistoryRecord>()
        for (record in inYear) {
            val ms = record.timeReadMs.coerceAtLeast(0L)
            val at = Instant.fromEpochMilliseconds(record.timestampEpochMillis).toLocalDateTime(zone)
            months[at.date.month.ordinal] += ms
            byHour[at.hour] += ms
            if (record.isNovel) novels += ms else comics += ms
            timeByTitle[record.series] = (timeByTitle[record.series] ?: 0L) + ms
            chaptersByTitle[record.series] = (chaptersByTitle[record.series] ?: 0) + 1
            val seen = latest[record.series]
            if (seen == null || record.timestampEpochMillis > seen.timestampEpochMillis) latest[record.series] = record
        }
        val top =
            timeByTitle.entries
                .filter { it.value > 0L }
                .sortedByDescending { it.value }
                .take(TOP)
                .mapNotNull { (series, ms) ->
                    latest[series]?.let { RecapTitle(series, it.title, it.coverUrl, null, ms, chaptersByTitle[series] ?: 0) }
                }
        val best = perDay.maxByOrNull { it.value }?.takeIf { it.value > 0L }
        val total = comics + novels
        val timedDays = perDay.count { it.value > 0L }
        val longest = ReadingDays.longestStreak(days)
        val weekday = ReadingDays.busiestWeekday(perDay)
        val hour =
            byHour
                .withIndex()
                .maxByOrNull { it.value }
                ?.takeIf { it.value > 0L }
                ?.index
        return YearRecap(
            year = year,
            hasData = true,
            isSeason = season,
            totalTimeMs = total,
            chaptersRead = inYear.size,
            titlesRead = timeByTitle.size,
            daysRead = days.size,
            longestStreakDays = longest,
            monthsMs = months.toList(),
            busiestMonth =
                months
                    .withIndex()
                    .maxByOrNull { it.value }
                    ?.takeIf { it.value > 0L }
                    ?.index
                    ?.plus(1),
            busiestWeekday = weekday,
            busiestHour = hour,
            bestDay = best?.key,
            bestDayMs = best?.value ?: 0L,
            comicsMs = comics,
            novelsMs = novels,
            topTitles = top,
            grid = YearGrid.build(perDay, minOf(today, last)),
            persona = personaOf(longest, if (timedDays == 0) 0L else total / timedDays, hour, weekday),
        )
    }

    /** One word for the year, by the first rule that holds: a month's run, long days, the night, the morning, the weekend. */
    fun personaOf(
        longestStreak: Int,
        averageMsPerDay: Long,
        busiestHour: Int?,
        busiestWeekday: Int?,
    ): RecapPersona =
        when {
            longestStreak >= STREAKER_DAYS -> RecapPersona.Streaker
            averageMsPerDay >= MARATHON_MS -> RecapPersona.Marathoner
            busiestHour != null && (busiestHour >= NIGHT_FROM || busiestHour <= NIGHT_TO) -> RecapPersona.NightOwl
            busiestHour != null && busiestHour in EARLY_FROM..EARLY_TO -> RecapPersona.EarlyBird
            busiestWeekday != null && busiestWeekday >= SATURDAY -> RecapPersona.WeekendReader
            else -> RecapPersona.Steady
        }
}
