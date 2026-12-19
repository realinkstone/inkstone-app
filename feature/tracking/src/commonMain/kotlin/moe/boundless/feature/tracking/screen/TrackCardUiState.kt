package moe.boundless.feature.tracking.screen

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackedEntrySnapshot
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.TrackerScoreFormat

/** One connected tracker as the tracking card of a title shows it. */
public data class TrackCardRow(
    val tracker: TrackerId,
    /** The tracker asked the reader to connect again, so it cannot be used now. */
    val needsReauth: Boolean,
    /** The id of the title at the tracker, or null while the title is not linked. */
    val mediaId: String?,
    /** The tracker's own page for the linked title. */
    val mediaUrl: String?,
    /** What was last seen of the entry, or null before the first read. */
    val entry: TrackedEntrySnapshot?,
    val scoreFormat: TrackerScoreFormat,
) {
    public val isLinked: Boolean get() = mediaId != null
}

/** The search of one tracker for the title to link. */
public data class TrackSearchState(
    val tracker: TrackerId,
    val query: String,
    val results: List<TrackSearchResult> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    /** The result being linked now. */
    val linking: String? = null,
)

/** Where the card asks the platform to go. */
public sealed interface TrackCardDestination {
    public data class OpenBrowser(
        val url: String,
    ) : TrackCardDestination
}

/** Everything the tracking card of one title shows. */
public data class TrackCardUiState(
    /** A Boundless account is signed in. Without one the card offers to sign in. */
    val signedIn: Boolean = false,
    /** Connected trackers, in the order of the Tracking page. Empty when none is connected. */
    val rows: List<TrackCardRow> = emptyList(),
    val refreshing: Boolean = false,
    val search: TrackSearchState? = null,
    /** The tracker whose entry the editor shows. */
    val editing: TrackerId? = null,
    /** The tracker the reader is asked to confirm removing the title from the list at. */
    val pendingRemoval: TrackerId? = null,
    /** Trackers Link All would bind now. */
    val linkAllCandidates: List<TrackerId> = emptyList(),
    val message: UserMessage? = null,
    val navRequest: NavRequest<TrackCardDestination>? = null,
)
