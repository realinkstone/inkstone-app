package moe.boundless.kmp.series.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import moe.boundless.feature.series.ResumeAction
import moe.boundless.kmp.R
import kotlin.math.roundToInt

/** What the Continue button says: a format string and, when the reader stopped partway through the chapter, the percent. */
@Immutable
internal data class ResumeLabel(
    /** Takes the chapter's name as its first argument and, when [percent] is not null, the percent as its second. */
    @StringRes val res: Int,
    val percent: Int?,
)

private const val PERCENT = 100
private const val LAST_SHOWN_PERCENT = 98

/**
 * The whole percent the reader stopped at inside the chapter Continue opens, or null when the button says none. The Flutter row
 * writes a percent for 1 to 98 only: zero is a chapter from the top, and 99 and 100 are a chapter as good as finished. A button
 * that starts the title has no place to quote.
 */
internal fun ResumeAction.savedPercent(): Int? {
    // roundToInt refuses a value that is not a number.
    if (!isContinue || progressFraction.isNaN()) return null
    val percent = (progressFraction * PERCENT).roundToInt()
    return if (percent in 1..LAST_SHOWN_PERCENT) percent else null
}

/** The label of the button: "Start reading" before the reader has begun, "Continue" after it, with the saved percent when there is one. */
internal fun ResumeAction.label(): ResumeLabel {
    val percent = savedPercent()
    return when {
        percent != null -> ResumeLabel(R.string.series_continue_with_percent, percent)
        else -> ResumeLabel(labelRes(), percent = null)
    }
}
