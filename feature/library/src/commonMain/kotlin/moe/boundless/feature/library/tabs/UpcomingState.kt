package moe.boundless.feature.library.tabs

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReleaseConfidence

/** One title with its predicted next chapter. */
public data class UpcomingRow(
    val series: SeriesRef,
    val title: String,
    val sourceLabel: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val pinned: Boolean,
    val unreadCount: Int,
    /** When the next chapter is expected: the habitual weekday of the title when it has one, else the date its own rhythm gives. */
    val expectedAtEpochMillis: Long,
    /** Calendar days from today to the expected day: 0 today, negative for a title that is late. */
    val daysAway: Int,
    /** The title's usual gap between chapters, in whole days (at least 1). */
    val intervalDays: Int,
    /** The weekdays the title usually comes out on, a bit for each of Monday (bit 0) to Sunday (bit 6): 0 when it names none. */
    val weekdays: Int = 0,
    /** How many days either side the day could fall, 0 when the title is on time to the day. */
    val windowDays: Int,
    val confidence: ReleaseConfidence,
    /** The source says the title is on hiatus. */
    val onHiatus: Boolean,
)

/** The titles expected on one day. */
public data class UpcomingDay(
    val epochDay: Int,
    /** ISO weekday of the day, 1 Monday to 7 Sunday. */
    val weekday: Int,
    /** Calendar days from today, at least 0. */
    val daysAway: Int,
    val rows: List<UpcomingRow>,
)

/** Why the tab has nothing to list. */
public enum class UpcomingEmpty {
    /** The tab has something to list. */
    None,

    /** No saved title has a prediction yet: update checks need a few dated chapters of a title to find its rhythm. */
    NothingPredicted,

    /** Titles have predictions but the settings leave all of them out. */
    AllHidden,

    /** Predictions exist and are listed in no section the settings show, since every one is further off than the horizon. */
    NothingSoon,
}

/** Everything the Upcoming tab shows. */
public data class UpcomingUiState(
    val isLoaded: Boolean = false,
    /** Titles past their expected day, the longest overdue first. */
    val late: List<UpcomingRow> = emptyList(),
    /** Titles by the day they are expected, soonest first. */
    val days: List<UpcomingDay> = emptyList(),
    /** Titles far past their own rhythm, or on hiatus, the longest first. */
    val stalled: List<UpcomingRow> = emptyList(),
    /** Titles listed in all sections. */
    val shown: Int = 0,
    /** Titles with a prediction that the settings leave out. */
    val hidden: Int = 0,
    val empty: UpcomingEmpty = UpcomingEmpty.None,
    /** The title the reader just hid, for the Undo on offer. */
    val undo: UpcomingUndo? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<UpcomingDestination>? = null,
)

/** A hide the reader can take back. [id] is unique, so a second hide is a second offer. */
public data class UpcomingUndo(
    val id: Long,
    val title: String,
    val series: SeriesRef,
)

/** Where the Upcoming tab asks the navigation layer to go. */
public sealed interface UpcomingDestination {
    /** A title's page. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : UpcomingDestination

    /** The Upcoming settings page. */
    public data object OpenSettings : UpcomingDestination
}

/** What the reader can do on the Upcoming tab. */
public sealed interface UpcomingEvent {
    /** The tab came on screen: it reads the predictions and follows the library. */
    public data object ScreenStarted : UpcomingEvent

    /** The tab left the screen. */
    public data object ScreenStopped : UpcomingEvent

    /** Opens the page of a title. */
    public data class OpenTitle(
        val series: SeriesRef,
    ) : UpcomingEvent

    /** Stops predicting [series]: it goes on the list of hidden titles, which the settings page can empty. */
    public data class HideTitle(
        val series: SeriesRef,
        val title: String,
    ) : UpcomingEvent

    /** Takes back the hide [id]. */
    public data class UndoHide(
        val id: Long,
    ) : UpcomingEvent

    /** The offer [id] was shown and let go. */
    public data class UndoDismissed(
        val id: Long,
    ) : UpcomingEvent

    /** Opens the settings page. */
    public data object OpenSettings : UpcomingEvent

    /** The message [id] was shown. */
    public data class MessageShown(
        val id: Long,
    ) : UpcomingEvent

    /** The request [id] was performed. */
    public data class NavHandled(
        val id: Long,
    ) : UpcomingEvent
}
