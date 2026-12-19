package moe.boundless.feature.library.tabs

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.UpdatesFeedSettings

/** How long ago a group of updates is, in the words the views use. */
public enum class UpdatesDay {
    Today,
    Yesterday,
    ThisWeek,
    Earlier,
}

/** The titles that gained chapters on one [day], newest first. [day] is null for the one list with no day headings. */
public data class UpdatesGroup(
    val day: UpdatesDay?,
    val rows: List<LibraryRow>,
)

/** A clear of the feed that can be taken back. [id] is the id of the message that said the feed was cleared. */
public data class UpdatesUndo(
    val id: Long,
)

/** Everything the Updates tab shows. */
public data class UpdatesUiState(
    val isLoaded: Boolean = false,
    val groups: List<UpdatesGroup> = emptyList(),
    /** Titles in all groups. */
    val total: Int = 0,
    /** The most titles the feed lists (Updates Feed Limit). */
    val limit: Int = UpdatesFeedSettings.DEFAULT_LIMIT,
    /** The feed is headed by day (Group Updates by Date). */
    val groupByDate: Boolean = true,
    /** A check for new chapters is running. */
    val isChecking: Boolean = false,
    /** When the last check finished, or null before the first one. */
    val lastCheckedAtEpochMillis: Long? = null,
    val message: UserMessage? = null,
    /** The clear the reader can still take back; null when none is on offer. A clear that also reset the badges is never offered. */
    val undo: UpdatesUndo? = null,
    val navRequest: NavRequest<UpdatesDestination>? = null,
)

/** Where the Updates tab asks the navigation layer to go. */
public sealed interface UpdatesDestination {
    /** A title's page. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : UpdatesDestination
}

/** What the reader can do on the Updates tab. */
public sealed interface UpdatesEvent {
    /** The tab came on screen: it reads the library and follows its changes. */
    public data object ScreenStarted : UpdatesEvent

    /** The tab left the screen: it stops following. */
    public data object ScreenStopped : UpdatesEvent

    /** Checks the library for new chapters now. */
    public data object CheckNow : UpdatesEvent

    /** Opens the page of a title. */
    public data class OpenTitle(
        val series: SeriesRef,
    ) : UpdatesEvent

    /** Keeps [limit] titles in the feed: one of 50, 100, 200, 500 and 1000. It is saved. */
    public data class SetLimit(
        val limit: Int,
    ) : UpdatesEvent

    /** Turns the day headings on or off. It is saved. */
    public data class SetGroupByDate(
        val enabled: Boolean,
    ) : UpdatesEvent

    /** Empties the feed; with [alsoBadges] the new chapter badges of the Library go too. */
    public data class ClearFeed(
        val alsoBadges: Boolean,
    ) : UpdatesEvent

    /** Takes back the clear offered as [id]: the feed lists again what it listed before. */
    public data class UndoClear(
        val id: Long,
    ) : UpdatesEvent

    /** The offer to take back the clear [id] ran out or was closed. */
    public data class UndoDismissed(
        val id: Long,
    ) : UpdatesEvent

    /** The message [id] was shown. */
    public data class MessageShown(
        val id: Long,
    ) : UpdatesEvent

    /** The request [id] was performed. */
    public data class NavHandled(
        val id: Long,
    ) : UpdatesEvent
}
