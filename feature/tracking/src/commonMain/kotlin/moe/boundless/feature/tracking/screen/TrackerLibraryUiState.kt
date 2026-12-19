package moe.boundless.feature.tracking.screen

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackerId

/** One title of the reader's list at a tracker, as a row of the Tracker Library page draws it. */
public data class TrackerLibraryItem(
    val remoteId: String,
    val title: String,
    val coverUrl: String?,
    val status: LocalTrackStatus?,
    val progress: Int,
    val totalChapters: Int?,
    /** The score as the tracker writes it ("84/100", "8/10"), or null when none is set. */
    val scoreText: String?,
    val format: String?,
    /** The Library title linked to this entry, or null when none is. */
    val linked: SeriesRef?,
)

/** One status pill: [status] null is All. */
public data class TrackerStatusChip(
    val status: LocalTrackStatus?,
    val count: Int,
)

/** Where the Tracker Library page asks the platform to go. */
public sealed interface TrackerLibraryDestination {
    /** The page of a Library title. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : TrackerLibraryDestination

    /** The Search tab, which has the title to look up in every source. */
    public data object ShowSearch : TrackerLibraryDestination
}

/** Everything the Tracker Library page shows. */
public data class TrackerLibraryUiState(
    val tracker: TrackerId,
    val isLoading: Boolean = true,
    /** The sentence the tracker's last answer failed with, shown with Retry. */
    val error: String? = null,
    /** The titles the status pill and the search leave, A to Z. */
    val items: List<TrackerLibraryItem> = emptyList(),
    val chips: List<TrackerStatusChip> = emptyList(),
    /** The status shown, or null for All. */
    val filter: LocalTrackStatus? = null,
    val query: String = "",
    /** Every title of the list, before the pill and the search. */
    val total: Int = 0,
    /** How many of them are linked to a Library title. */
    val linkedCount: Int = 0,
    /** Link Library Titles is running. */
    val matching: Boolean = false,
    val message: UserMessage? = null,
    val navRequest: NavRequest<TrackerLibraryDestination>? = null,
)

/** What the reader can do on the Tracker Library page. */
public sealed interface TrackerLibraryEvent {
    /** Reads the list again from the tracker. */
    public data object Refresh : TrackerLibraryEvent

    /** Shows one status ([status] null for All). */
    public data class SelectFilter(
        val status: LocalTrackStatus?,
    ) : TrackerLibraryEvent

    public data class SetQuery(
        val text: String,
    ) : TrackerLibraryEvent

    /** Looks the title [remoteId] up in every source, to add it to the Library. */
    public data class FindInSources(
        val remoteId: String,
    ) : TrackerLibraryEvent

    /** Opens the Library title linked to [remoteId]. */
    public data class OpenSeries(
        val remoteId: String,
    ) : TrackerLibraryEvent

    /** Links every Library title that has exactly one perfect match on this list. */
    public data object LinkMatches : TrackerLibraryEvent

    public data class MessageShown(
        val id: Long,
    ) : TrackerLibraryEvent

    public data class NavHandled(
        val id: Long,
    ) : TrackerLibraryEvent
}
