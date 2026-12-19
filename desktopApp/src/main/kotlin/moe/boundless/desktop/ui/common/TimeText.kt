package moe.boundless.desktop.ui.common

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private const val SECOND = 1_000L
private const val MINUTE = 60 * SECOND
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR
private const val WEEK = 7 * DAY

/**
 * "just now", "5 minutes ago", "2 hours ago", "yesterday", "3 days ago", then a date: how long before [nowMillis] [thenMillis] was,
 * in the words the Android app uses. Empty for a missing time. A time in the future reads as "just now", so a clock that runs a
 * little ahead of the server's never prints a negative age.
 */
internal fun relativeTime(
    thenMillis: Long?,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String {
    if (thenMillis == null || thenMillis <= 0L) return ""
    val age = nowMillis - thenMillis
    return when {
        age < MINUTE -> "just now"
        age < HOUR -> plural(age / MINUTE, "minute")
        age < DAY -> plural(age / HOUR, "hour")
        age < 2 * DAY -> "yesterday"
        age < WEEK -> plural(age / DAY, "day")
        else -> dateOnly(thenMillis, zone, locale)
    }
}

private fun plural(
    count: Long,
    unit: String,
): String = if (count == 1L) "1 $unit ago" else "$count ${unit}s ago"

/** A medium date, such as "Oct 25, 2026". Empty for a missing time. */
internal fun dateOnly(
    millis: Long?,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String =
    if (millis == null || millis <= 0L) {
        ""
    } else {
        DateTimeFormatter
            .ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(zone)
            .format(Instant.ofEpochMilli(millis))
    }

/** A medium date with a short time, such as "Oct 25, 2026, 9:00 AM". Empty for a missing time. */
internal fun dateTime(
    millis: Long?,
    zone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): String =
    if (millis == null || millis <= 0L) {
        ""
    } else {
        DateTimeFormatter
            .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .withZone(zone)
            .format(Instant.ofEpochMilli(millis))
    }
