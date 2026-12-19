package moe.boundless.feature.library.tabs

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.model.library.HistoryRecord
import kotlin.time.Instant

/** One calendar day of reading. [dayOfWeek] is 1 for Monday to 7 for Sunday, so the views order and name days by their locale. */
public data class DayReading(
    /** The day as a count of days since 1970-01-01 in the reader's zone: the key to compare and to step back by one. */
    val epochDay: Int,
    val dayOfWeek: Int,
    val readMs: Long,
    val isToday: Boolean,
)

/** What the history says about when the reader read: time per day, streaks and the habit of the week. Pure, so it is tested alone. */
internal object ReadingDays {
    /** The calendar day of [epochMillis] in [zone]. */
    fun dayOf(
        epochMillis: Long,
        zone: TimeZone,
    ): Int =
        Instant
            .fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(zone)
            .date
            .toEpochDays()
            .toInt()

    /** The ISO weekday of [epochDay]: 1 Monday to 7 Sunday. */
    fun weekdayOf(epochDay: Int): Int = LocalDate.fromEpochDays(epochDay).dayOfWeek.isoDayNumber

    /** The time read on each day, by the day each chapter was last read (the history keeps one row per chapter). */
    fun perDay(
        records: List<HistoryRecord>,
        zone: TimeZone,
    ): Map<Int, Long> {
        val days = HashMap<Int, Long>()
        for (record in records) {
            val day = dayOf(record.timestampEpochMillis, zone)
            days[day] = (days[day] ?: 0L) + record.timeReadMs.coerceAtLeast(0L)
        }
        return days
    }

    /**
     * The time read on each day with the hours the app has kept ([hours], keyed by the UTC hour) set over the rows of the history: a
     * chapter reread on a later day no longer moves its whole time to that day. Rows older than the first hour kept stand as they
     * were, and a day with an hour kept is a day read even with no time in it.
     */
    fun perDayWithHours(
        records: List<HistoryRecord>,
        hours: Map<Long, Long>,
        zone: TimeZone,
    ): Map<Int, Long> {
        if (hours.isEmpty()) return perDay(records, zone)
        val firstMs = hours.keys.min() * HOUR_MS
        val days = HashMap(perDay(records.filter { it.timestampEpochMillis < firstMs }, zone))
        for ((hour, ms) in hours) {
            val day = dayOf(hour * HOUR_MS, zone)
            days[day] = (days[day] ?: 0L) + ms.coerceAtLeast(0L)
        }
        // A row newer than the first hour whose hour was cleared away still marks its day.
        for (record in records) if (record.timestampEpochMillis >= firstMs) days.getOrPut(dayOf(record.timestampEpochMillis, zone)) { 0L }
        return days
    }

    private const val HOUR_MS = 3_600_000L

    /**
     * The run of days read, ending today. A day with no reading yet does not break a run that reached yesterday: the reader still has
     * the day to keep it.
     */
    fun streak(
        readDays: Set<Int>,
        today: Int,
    ): Int {
        var day = if (today in readDays) today else today - 1
        var length = 0
        while (day in readDays) {
            length++
            day--
        }
        return length
    }

    /** The longest run of consecutive days in [readDays]. */
    fun longestStreak(readDays: Set<Int>): Int {
        var best = 0
        for (day in readDays) {
            if (day - 1 in readDays) continue
            var length = 1
            while (day + length in readDays) length++
            if (length > best) best = length
        }
        return best
    }

    /** The last [count] days ending today, oldest first, each with its time. */
    fun lastDays(
        perDay: Map<Int, Long>,
        today: Int,
        count: Int,
    ): List<DayReading> =
        (count - 1 downTo 0).map { back ->
            val day = today - back
            DayReading(epochDay = day, dayOfWeek = weekdayOf(day), readMs = perDay[day] ?: 0L, isToday = back == 0)
        }

    /** The weekday (1 Monday to 7 Sunday) with the most time read in all, or null when nothing was read. */
    fun busiestWeekday(perDay: Map<Int, Long>): Int? {
        val byWeekday = HashMap<Int, Long>()
        for ((day, ms) in perDay) byWeekday[weekdayOf(day)] = (byWeekday[weekdayOf(day)] ?: 0L) + ms
        return byWeekday.maxByOrNull { it.value }?.takeIf { it.value > 0L }?.key
    }
}
