package moe.boundless.ui.app.community

import moe.boundless.feature.library.tabs.UpcomingRow
import moe.boundless.feature.library.tabs.UpcomingUiState

/** How often a title comes out, before it is put into words. */
public sealed interface UpcomingRhythm {
    public data object Hiatus : UpcomingRhythm

    public data object EveryDay : UpcomingRhythm

    public data object EveryWeek : UpcomingRhythm

    public data class EveryWeekday(
        val days: String,
    ) : UpcomingRhythm

    public data class EveryOtherWeekday(
        val days: String,
    ) : UpcomingRhythm

    public data object EveryTwoWeeks : UpcomingRhythm

    public data class EveryDays(
        val count: Int,
    ) : UpcomingRhythm
}

/** The rules of the Upcoming page. Pure, so a test pins them. */
public object UpcomingRules {
    private const val WEEK_MIN = 6
    private const val WEEK_MAX = 8
    private const val FORTNIGHT_MIN = 13
    private const val FORTNIGHT_MAX = 15

    /**
     * The rhythm of a title: on hiatus, or the usual weekdays [days] (already joined, null when the title names none) and the gap
     * of [intervalDays] days between chapters. [dayCount] is how many weekdays it names.
     */
    public fun rhythm(
        intervalDays: Int,
        onHiatus: Boolean,
        days: String?,
        dayCount: Int,
    ): UpcomingRhythm =
        when {
            onHiatus -> UpcomingRhythm.Hiatus
            dayCount > 1 && days != null && intervalDays <= WEEK_MAX -> UpcomingRhythm.EveryWeekday(days)
            intervalDays == 1 -> UpcomingRhythm.EveryDay
            intervalDays in WEEK_MIN..WEEK_MAX && days != null -> UpcomingRhythm.EveryWeekday(days)
            intervalDays in WEEK_MIN..WEEK_MAX -> UpcomingRhythm.EveryWeek
            intervalDays in FORTNIGHT_MIN..FORTNIGHT_MAX && days != null -> UpcomingRhythm.EveryOtherWeekday(days)
            intervalDays in FORTNIGHT_MIN..FORTNIGHT_MAX -> UpcomingRhythm.EveryTwoWeeks
            else -> UpcomingRhythm.EveryDays(intervalDays)
        }

    /** A stable key of a title's row. */
    public fun rowKey(row: UpcomingRow): String = "${row.series.sourceId}:${row.series.mangaId}"

    /** Every row of the page, in the order it is listed. */
    public fun rowsOf(state: UpcomingUiState): List<UpcomingRow> = state.late + state.days.flatMap { it.rows } + state.stalled
}
