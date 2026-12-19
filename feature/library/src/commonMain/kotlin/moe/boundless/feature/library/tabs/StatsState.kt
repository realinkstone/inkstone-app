package moe.boundless.feature.library.tabs

import moe.boundless.core.common.NavRequest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.StatisticsPeriod

private const val HOURS_IN_DAY = 24

/** A title the reader spent time on, for the top of the Stats tab. */
public data class TopTitle(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val timeReadMs: Long,
)

/** Everything the Stats tab shows. */
public data class StatsUiState(
    val isLoaded: Boolean = false,
    /** The history holds anything at all, whatever the period and type narrow the figures to. False shows the empty page. */
    val hasHistory: Boolean = false,
    /** Time read in all, the reading banked from rows the history no longer holds included. */
    val totalTimeReadMs: Long = 0L,
    val titlesInLibrary: Int = 0,
    /** Chapters in the history. */
    val chaptersRead: Int = 0,
    /** Days in a row read, ending today or yesterday. */
    val streakDays: Int = 0,
    val longestStreakDays: Int = 0,
    /** Distinct days the history has reading on. */
    val daysRead: Int = 0,
    /** The last 14 days, oldest first, the last one today. */
    val lastDays: List<DayReading> = emptyList(),
    /** The last year as weeks, for the heat grid: every day read, brighter for more time. Follows the Type, not the Period. */
    val year: YearHeat = YearHeat(),
    /** Time read in the last seven days. */
    val thisWeekMs: Long = 0L,
    /** Time read in the seven days before that. */
    val lastWeekMs: Long = 0L,
    /** The weekday (1 Monday to 7 Sunday) the reader reads most on, or null when nothing was read. */
    val busiestWeekday: Int? = null,
    /** The time of an average day the reader read on. */
    val averageMsPerReadingDay: Long = 0L,
    /** The titles with the most time, most first. */
    val topTitles: List<TopTitle> = emptyList(),
    /** Time spent on comics and on novels, in the history. */
    val comicsMs: Long = 0L,
    val novelsMs: Long = 0L,
    /** The window the figures cover (Statistics Period). Streaks and the bars of the last days have their own. */
    val period: StatisticsPeriod = StatisticsPeriod.Week,
    /** The titles the figures count (Statistics Type). */
    val contentKind: LibraryContentType = LibraryContentType.All,
    /** The time read in each hour of the day, 24 values from midnight, over the period and type. */
    val timeOfDayMs: List<Long> = List(HOURS_IN_DAY) { 0L },
    /** The hour (0 to 23) the reader reads most in, or null when no time was recorded. */
    val busiestHour: Int? = null,
    /** Reading time is being counted (Collect Reading Statistics). When it is off the page says so. */
    val collectEnabled: Boolean = true,
    /** The series page shows about how long a title will take (Show Estimated Reading Time Left). */
    val showReadingTimeEstimate: Boolean = true,
    /** The Year in Boundless story for the current year (the last one in January): all the year's figures. Whole history, not the Period. */
    val recap: YearRecap = YearRecap(year = 0),
    val navRequest: NavRequest<StatsDestination>? = null,
)

/** Where the Stats tab asks the navigation layer to go. */
public sealed interface StatsDestination {
    /** A title's page. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : StatsDestination
}

/** What the reader can do on the Stats tab. */
public sealed interface StatsEvent {
    /** The tab came on screen. */
    public data object ScreenStarted : StatsEvent

    /** The tab left the screen. */
    public data object ScreenStopped : StatsEvent

    /** Opens the page of a title. */
    public data class OpenTitle(
        val series: SeriesRef,
    ) : StatsEvent

    /** Rolls the figures over [period]. It is saved. */
    public data class SetPeriod(
        val period: StatisticsPeriod,
    ) : StatsEvent

    /** Counts all titles, only comics or only novels. It is saved. */
    public data class SetContentKind(
        val kind: LibraryContentType,
    ) : StatsEvent

    /** Turns reading time collection on or off (Collect Reading Statistics). It is saved. */
    public data class SetCollectEnabled(
        val enabled: Boolean,
    ) : StatsEvent

    /** Turns the time left line of a title page on or off (Show Estimated Reading Time Left). It is saved. */
    public data class SetShowReadingTimeEstimate(
        val enabled: Boolean,
    ) : StatsEvent

    /** The request [id] was performed. */
    public data class NavHandled(
        val id: Long,
    ) : StatsEvent
}
