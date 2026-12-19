package moe.boundless.feature.history.grouping

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.toLocalIsoWeekDate
import moe.boundless.feature.history.RecencyBucket
import kotlin.time.Instant

private const val DAYS_IN_WEEK = 7
private const val JANUARY = 1
private const val DECEMBER = 12

/**
 * The bucket of [date] seen from [today] (the Flutter `recencyBucket`): Today, Yesterday, This Week and Last Week by real ISO
 * week and not a rolling seven days, This Month, Last Month, then a month with the year shown only when it is not this year. A
 * date after today is Today, as it is in Flutter.
 */
internal fun recencyBucket(
    date: LocalDate,
    today: LocalDate,
): RecencyBucket {
    val daysAgo = today.toEpochDays() - date.toEpochDays()
    if (daysAgo <= 0L) return RecencyBucket.Today
    if (daysAgo == 1L) return RecencyBucket.Yesterday

    val dateWeek = date.toLocalIsoWeekDate()
    val thisWeek = today.toLocalIsoWeekDate()
    if (dateWeek.isoWeekYear == thisWeek.isoWeekYear && dateWeek.isoWeekNumber == thisWeek.isoWeekNumber) return RecencyBucket.ThisWeek
    val lastWeek = today.minus(DAYS_IN_WEEK, DateTimeUnit.DAY).toLocalIsoWeekDate()
    if (dateWeek.isoWeekYear == lastWeek.isoWeekYear && dateWeek.isoWeekNumber == lastWeek.isoWeekNumber) return RecencyBucket.LastWeek

    val month = date.month.number
    if (month == today.month.number && date.year == today.year) return RecencyBucket.ThisMonth
    val lastMonth = if (today.month.number == JANUARY) DECEMBER else today.month.number - 1
    val lastMonthYear = if (today.month.number == JANUARY) today.year - 1 else today.year
    if (month == lastMonth && date.year == lastMonthYear) return RecencyBucket.LastMonth

    return RecencyBucket.Month(year = date.year, month = month, showYear = date.year != today.year)
}

/** The calendar day of a moment in [zone]. */
internal fun dayOf(
    epochMillis: Long,
    zone: TimeZone,
): LocalDate = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(zone).date
