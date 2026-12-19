package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef

/** How sure a release estimate is of its own next date. */
public enum class ReleaseConfidence {
    High,
    Medium,
    Low,
}

/**
 * When a title's next chapter is likely to land, from the spacing of its own past releases (the Flutter
 * `ReleaseCadenceEstimate`). Smart Skip reads [nextExpectedAtEpochMillis]; the upcoming releases slice reads the rest.
 */
public data class ReleaseEstimate(
    val intervalMs: Long,
    val nextExpectedAtEpochMillis: Long,
    val sampleSize: Int,
    val confidence: ReleaseConfidence,
    /** How far the title's gaps usually stray from [intervalMs] (the median absolute deviation), 0 when not measured. */
    val deviationMs: Long = 0L,
    /** The days the title's releases landed on, as a [ReleaseDays] code: 0 when no day stands out, 1 to 7 for one weekday, more for several. */
    val habitualWeekday: Int = 0,
) {
    /** The weekdays of [habitualWeekday] as a mask, a bit for each of Monday (bit 0) to Sunday (bit 6). */
    val weekdayMask: Int get() = ReleaseDays.maskOf(habitualWeekday)
}

/**
 * What an update check saw for one saved title: the chapter total its source reported, the newest release time among its
 * chapters, and the cadence estimate the same chapter list gave. [count] is null for a source that reported none.
 */
public data class ChapterObservation(
    val series: SeriesRef,
    val count: Int?,
    val latestChapterAtEpochMillis: Long?,
    /** The estimate this list supports, or null to retract one the list no longer supports. */
    val estimate: ReleaseEstimate?,
)

/** A title that gained chapters in one batch of observations, with what a notification needs to name it. */
public data class NewChapterArrival(
    val series: SeriesRef,
    val title: String,
    val delta: Int,
    val contentRating: ContentRating?,
)

/** What applying a batch of observations did. */
public data class ObservationResult(
    /** Titles whose new chapter count rose, in the order the batch listed them. */
    val arrivals: List<NewChapterArrival>,
    /** Titles whose stored counts or dates changed at all. */
    val changedTitles: Int,
)
