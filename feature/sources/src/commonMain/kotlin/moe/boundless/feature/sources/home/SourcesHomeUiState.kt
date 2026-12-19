package moe.boundless.feature.sources.home

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.sources.MediumFilter

/** One installed source as the Sources screen lists it. */
public data class InstalledSourceItem(
    val id: String,
    val name: String,
    val version: String,
    val language: String?,
    val medium: SourceMedium,
    /** What to badge: the reader's override, else the rating the source declared. */
    val rating: SourceContentRating,
    val icon: ImageRef?,
    val pinned: Boolean,
    val enabled: Boolean,
    /** An update check for this one source is running. */
    val checkingUpdate: Boolean,
    /** Whether it can move within the list as filtered, so a view disables the arrow instead of guessing. */
    val canMoveUp: Boolean,
    val canMoveDown: Boolean,
)

/** A repository the reader added. Its catalog is fetched when it is opened, not here. */
public data class RepoItem(
    val url: String,
    val name: String,
)

/** A repository the reader asked to add, held until they accept the [terms]. */
public data class PendingRepoItem(
    val url: String,
    val name: String,
    /** The statements to tick, from [RepoTerms]. */
    val terms: List<String>,
)

/** A source whose update at launch newly allowed these hosts. The reader should know, so the report names them. */
public data class WidenedHostsItem(
    /** The source's id, the stable key of the report's list: two sources can share a name. */
    val sourceId: String,
    val sourceName: String,
    val hosts: List<String>,
)

/** What the silent update at launch changed, shown until the reader dismisses it. */
public data class LaunchReportItem(
    /** Sources updated at launch. */
    val updated: Int,
    /** Sources whose update widened the hosts they may reach, in name order and then id order. */
    val widened: List<WidenedHostsItem>,
)

/** Whether the sweep over every installed source is running. */
public enum class UpdateCheckStatus {
    Idle,
    Checking,
}

/** Where the Sources screen asks the navigation layer to go. */
public sealed interface SourcesDestination {
    /** Opens the catalog of the repository at [repoUrl]. */
    public data class RepoCatalog(
        val repoUrl: String,
    ) : SourcesDestination

    /** Opens the settings of the source with [sourceId]. */
    public data class SourceSettings(
        val sourceId: String,
    ) : SourcesDestination
}

/** Everything the Sources screen shows. */
public data class SourcesHomeUiState(
    /** The installed sources under [mediumFilter], pinned first and then in the reader's own order. */
    val installed: List<InstalledSourceItem> = emptyList(),
    /** How many sources are installed before the filter, so the empty state can tell none installed from none matching. */
    val installedCount: Int = 0,
    val mediumFilter: MediumFilter = MediumFilter.All,
    val repos: List<RepoItem> = emptyList(),
    /** The address in the add field. The view keeps its own text and sends changes; this restores it. */
    val addRepoUrl: String = "",
    val addRepoError: String? = null,
    /** The repository waiting for the reader to accept the terms, or null. Nothing is saved until they do. */
    val pendingRepo: PendingRepoItem? = null,
    val updateCheck: UpdateCheckStatus = UpdateCheckStatus.Idle,
    /** What the update at launch changed and the reader has not dismissed, or null. */
    val launchReport: LaunchReportItem? = null,
    /** False until the installed list and the saved repositories have each been read once. */
    val isLoaded: Boolean = false,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SourcesDestination>? = null,
)

/** Which way a source moves in the list. */
public enum class MoveDirection {
    Up,
    Down,
}

/** What the reader can do on the Sources screen. */
public sealed interface SourcesHomeEvent {
    /** Shows only installed sources of the chosen medium. */
    public data class MediumFilterChanged(
        val filter: MediumFilter,
    ) : SourcesHomeEvent

    /** Pins the source to the top, or unpins it. */
    public data class TogglePinned(
        val sourceId: String,
    ) : SourcesHomeEvent

    /** Moves within the list as filtered, then applies the result as the new full order. */
    public data class Move(
        val sourceId: String,
        val direction: MoveDirection,
    ) : SourcesHomeEvent

    /** Checks one source for an update. */
    public data class CheckForUpdate(
        val sourceId: String,
    ) : SourcesHomeEvent

    /** The sweep over every installed source, which reports one message when it ends. */
    public data object CheckForUpdates : SourcesHomeEvent

    /** Uninstalls. The view confirms first. Fails the way the installer does, in a message. */
    public data class RemoveSource(
        val sourceId: String,
    ) : SourcesHomeEvent

    /** Opens a source's settings. */
    public data class OpenSettings(
        val sourceId: String,
    ) : SourcesHomeEvent

    /** The text in the add field changed. */
    public data class AddRepoUrlChanged(
        val url: String,
    ) : SourcesHomeEvent

    /**
     * Asks to add the address in the add field. An empty or invalid address sets the field's error; a good one becomes
     * [SourcesHomeUiState.pendingRepo], and nothing is saved until [ConfirmAddRepo].
     */
    public data object AddRepo : SourcesHomeEvent

    /** The reader accepted the terms: saves the pending repository and opens its catalog. */
    public data object ConfirmAddRepo : SourcesHomeEvent

    /** The reader backed out of the terms. The address stays in the field. */
    public data object CancelAddRepo : SourcesHomeEvent

    /** Closes the launch report card. */
    public data object DismissLaunchReport : SourcesHomeEvent

    /** Forgets a saved repository. What was installed from it stays. */
    public data class RemoveRepo(
        val url: String,
    ) : SourcesHomeEvent

    /** Opens a saved repository's catalog. */
    public data class OpenRepo(
        val url: String,
    ) : SourcesHomeEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : SourcesHomeEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SourcesHomeEvent
}
