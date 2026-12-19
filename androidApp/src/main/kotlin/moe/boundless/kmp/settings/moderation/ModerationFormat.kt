package moe.boundless.kmp.settings.moderation

import android.text.format.DateUtils
import java.text.DateFormat
import java.util.Date

/** "3 hours ago", "Yesterday" or a date, from a time in epoch milliseconds. Empty for a missing time. */
internal fun relativeTime(
    millis: Long?,
    now: Long = System.currentTimeMillis(),
): String =
    if (millis == null || millis <= 0L) {
        ""
    } else {
        DateUtils.getRelativeTimeSpanString(millis, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    }

/** A short date with the time, such as "Oct 25, 2026, 9:00 AM". */
internal fun dateTime(millis: Long?): String =
    if (millis == null ||
        millis <= 0L
    ) {
        ""
    } else {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))
    }

/** A short date, such as "Oct 25, 2026". */
internal fun dateOnly(millis: Long?): String =
    if (millis == null ||
        millis <= 0L
    ) {
        ""
    } else {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
    }
