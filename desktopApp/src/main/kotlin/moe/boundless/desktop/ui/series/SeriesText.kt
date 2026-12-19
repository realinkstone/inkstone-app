package moe.boundless.desktop.ui.series

import moe.boundless.core.model.SourceMedium
import moe.boundless.desktop.ui.common.Tr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs

/** The notices of a title page. */
internal object SeriesText {
    val NO_BROWSER: String get() = Tr.t("No browser could open the website.")
    val LINK_COPIED: String get() = Tr.t("Link copied. Paste it into a message to share this title.")
    val LINK_FAILED: String get() = Tr.t("The link could not be copied.")
    val NO_CLIPBOARD_PICTURE: String get() = Tr.t("The clipboard holds no picture.")
}

/**
 * The date a chapter row shows: relative text up to a week ("3 hr ago"), then the date in the reader's locale. A source that sent no
 * time, or a zero or negative one, shows nothing. A time in the future (a scheduled release) follows the same rule by its distance
 * from now.
 */
internal object ChapterDates {
    /** A chapter newer than this is written relative to now. */
    const val RELATIVE_LIMIT_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    fun text(
        timeMillis: Long?,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String? {
        if (timeMillis == null || timeMillis <= 0L) return null
        return if (abs(nowMillis - timeMillis) <
            RELATIVE_LIMIT_MILLIS
        ) {
            relative(timeMillis, nowMillis)
        } else {
            absolute(timeMillis, zone, locale)
        }
    }

    /** "Just now", "5 min ago", "3 hr ago", "Yesterday", "4 days ago", and the same ahead of now ("in 3 hr", "Tomorrow"). */
    fun relative(
        timeMillis: Long,
        nowMillis: Long,
    ): String {
        val distance = abs(nowMillis - timeMillis)
        val past = nowMillis >= timeMillis
        val unit =
            when {
                distance < MINUTE -> {
                    return "Just now"
                }

                distance < HOUR -> {
                    "${distance / MINUTE} min"
                }

                distance < DAY -> {
                    "${distance / HOUR} hr"
                }

                else -> {
                    val days = distance / DAY
                    return when {
                        days == 1L -> if (past) "Yesterday" else "Tomorrow"
                        past -> "$days days ago"
                        else -> "in $days days"
                    }
                }
            }
        return if (past) "$unit ago" else "in $unit"
    }

    fun absolute(
        timeMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String =
        DateTimeFormatter
            .ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(locale)
            .withZone(zone)
            .format(Instant.ofEpochMilli(timeMillis))
}
