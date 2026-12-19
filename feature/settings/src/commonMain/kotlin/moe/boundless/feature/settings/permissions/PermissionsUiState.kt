package moe.boundless.feature.settings.permissions

/** One row of the Permissions page: what the system says and the one thing the row offers. */
public data class PermissionItem(
    val id: PermissionId,
    val status: PermissionStatus,
    val action: PermissionAction,
)

/** Everything the Permissions page shows. */
public data class PermissionsUiState(
    val isLoaded: Boolean = false,
    /** The rows, in the order of the page. A permission this device lacks has no row. */
    val items: List<PermissionItem> = emptyList(),
    /** How many permissions need the reader. Zero means everything is set. */
    val attention: Int = 0,
    /** The system's question is on screen, so the buttons wait. */
    val busy: Boolean = false,
)

/** What the reader can do on the Permissions page. */
public sealed interface PermissionsEvent {
    /** Shows the system's question for [id]. */
    public data class Request(
        val id: PermissionId,
    ) : PermissionsEvent

    /** Opens the system's settings page for [id]. */
    public data class OpenSettings(
        val id: PermissionId,
    ) : PermissionsEvent

    /** The page came back to the front: something may have changed in the system's settings. */
    public data object Resumed : PermissionsEvent
}
