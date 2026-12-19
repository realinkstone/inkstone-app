package moe.boundless.feature.tracking.screen

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.feature.tracking.AutomationReport

/** Where a tracker stands on the Tracking page. */
public enum class TrackerRowStatus {
    Disconnected,
    Connecting,
    Connected,
    NeedsReconnect,
}

/** One tracker of the Tracking page. */
public data class TrackerRow(
    val tracker: TrackerId,
    val status: TrackerRowStatus,
    /** Who the reader is at the tracker, once connected. */
    val username: String?,
    /** The tracker asks for an email or username and a password, not the browser. */
    val usesPassword: Boolean,
    /** The tracker can list the reader's whole library, so Tracker Library and Auto Link have something to read. */
    val canList: Boolean = false,
)

/** The sign in sheet of a password tracker. */
public data class CredentialsRequest(
    val tracker: TrackerId,
    val busy: Boolean = false,
    /** What the tracker said when it refused the last try. */
    val error: String? = null,
)

/** Where the Tracking page asks the platform to go. */
public sealed interface TrackingDestination {
    /** The Tracker Library page of [tracker]. */
    public data class OpenLibrary(
        val tracker: TrackerId,
    ) : TrackingDestination

    /** Opens a tracker's page in the browser so the reader can approve the app. */
    public data class OpenBrowser(
        val url: String,
    ) : TrackingDestination

    /** The Account page, where the reader signs in to Boundless. */
    public data object OpenAccount : TrackingDestination
}

/** Everything the Tracking page shows. */
public data class TrackingUiState(
    val isLoaded: Boolean = false,
    /** A Boundless account is signed in. Trackers are tied to it. */
    val signedIn: Boolean = false,
    val loadFailed: Boolean = false,
    val rows: List<TrackerRow> = emptyList(),
    val credentials: CredentialsRequest? = null,
    /** The tracker the reader is asked to confirm signing out of. */
    val pendingDisconnect: TrackerId? = null,
    /** What the reader switched on for each tracker, and the days before Dropped. */
    val automation: TrackAutomationSettings = TrackAutomationSettings(),
    /** A sweep or a Link Library Titles run is going. */
    val automationRunning: Boolean = false,
    /** What the last sweep did, or null before the first. */
    val automationReport: AutomationReport? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<TrackingDestination>? = null,
)

/** What the reader can do on the Tracking page. */
public sealed interface TrackingEvent {
    /** Starts the sign in: the browser for most trackers, the sheet for Kitsu and MangaUpdates. */
    public data class Connect(
        val tracker: TrackerId,
    ) : TrackingEvent

    public data class SubmitCredentials(
        val identifier: String,
        val password: String,
    ) : TrackingEvent

    public data object DismissCredentials : TrackingEvent

    public data class AskDisconnect(
        val tracker: TrackerId,
    ) : TrackingEvent

    public data object ConfirmDisconnect : TrackingEvent

    public data object DismissDisconnect : TrackingEvent

    /** The browser was closed without coming back. */
    public data object CancelConnecting : TrackingEvent

    public data object Retry : TrackingEvent

    public data object OpenAccount : TrackingEvent

    /** Auto Link on or off for [tracker]. */
    public data class SetAutoLink(
        val tracker: TrackerId,
        val enabled: Boolean,
    ) : TrackingEvent

    /** Auto Update Status on or off for [tracker]. */
    public data class SetAutoStatus(
        val tracker: TrackerId,
        val enabled: Boolean,
    ) : TrackingEvent

    /** The days without reading before a title with chapters left is Dropped; 0 for never. */
    public data class SetDropAfter(
        val days: Int,
    ) : TrackingEvent

    /** Runs Auto Link and Auto Update Status over the whole Library now. */
    public data object RunAutomation : TrackingEvent

    /** Opens the Tracker Library page of [tracker]. */
    public data class OpenLibrary(
        val tracker: TrackerId,
    ) : TrackingEvent

    public data class MessageShown(
        val id: Long,
    ) : TrackingEvent

    public data class NavHandled(
        val id: Long,
    ) : TrackingEvent
}
