package moe.boundless.kmp.series.page

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Stable
import kotlin.math.abs

/**
 * How a release time is written, behind an interface so the choice between the two forms is plain Kotlin that a JVM test can
 * run: the real writer needs the Android framework.
 */
@Stable
internal interface ChapterDateFormats {
    /** Text such as "3 hours ago" or "2 days ago" for a time within a week of [nowMillis]. */
    fun relative(
        timeMillis: Long,
        nowMillis: Long,
    ): String

    /** The date in the reader's locale, for a time a week or more away. */
    fun absolute(timeMillis: Long): String
}

/** A chapter newer than this many milliseconds is written relative to now, as the platform does ("3 days ago"). */
internal const val RELATIVE_DATE_LIMIT_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

/**
 * The date a chapter row shows (design section 5.6): relative text up to a week, then the locale date. A source that sent no
 * time, or a zero or negative one, shows nothing. A time in the future (a scheduled release) follows the same rule by its
 * distance from now.
 */
internal fun chapterDateText(
    timeMillis: Long?,
    nowMillis: Long,
    formats: ChapterDateFormats,
): String? {
    if (timeMillis == null || timeMillis <= 0L) return null
    val distance = abs(nowMillis - timeMillis)
    return if (distance < RELATIVE_DATE_LIMIT_MILLIS) formats.relative(timeMillis, nowMillis) else formats.absolute(timeMillis)
}

/** The Android writer: `DateUtils` for both forms, so the words and the date order follow the reader's locale. */
@Stable
internal class AndroidChapterDateFormats(
    private val context: Context,
) : ChapterDateFormats {
    override fun relative(
        timeMillis: Long,
        nowMillis: Long,
    ): String =
        DateUtils
            .getRelativeTimeSpanString(timeMillis, nowMillis, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
            .toString()

    override fun absolute(timeMillis: Long): String = DateUtils.formatDateTime(context, timeMillis, ABSOLUTE_DATE_FLAGS)
}

private const val ABSOLUTE_DATE_FLAGS = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH
