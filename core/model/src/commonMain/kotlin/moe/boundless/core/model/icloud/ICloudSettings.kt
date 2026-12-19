package moe.boundless.core.model.icloud

/**
 * The iCloud Sync page's own choices (the Flutter `ICloudSyncStore`). Kept on this device and never carried in a backup: a restored
 * switch could start writing to a new device's iCloud Drive without the owner asking.
 */
public data class ICloudSettings(
    /**
     * Opt in, off at first: unlike Account Sync, this starts writing to the owner's iCloud Drive the moment it is on, with no sign in in
     * front of it, so it is a deliberate choice and not something that fires for every install that happens to have iCloud.
     */
    val enabled: Boolean = false,
    /** The last successful push or pull from this device, in epoch milliseconds, or null for never synced. */
    val lastSyncedAtEpochMillis: Long? = null,
    /** Pushes and pulls in the background while [enabled]. */
    val autoSync: Boolean = true,
    /** Offers the chapter being read to the owner's other Apple devices (Handoff). */
    val handoff: Boolean = true,
    /** Random per install, names this device's own file in the container. Null until first needed. */
    val deviceId: String? = null,
    /** The owner's own label for this device, or null until they rename it. */
    val deviceName: String? = null,
)
