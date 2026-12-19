package moe.boundless.feature.settings.permissions

/** Something Boundless asks the system for, or leans on the system for. The order here is the order of the page. */
public enum class PermissionId {
    /** Showing notifications: new chapter alerts, reading reminders and push. */
    Notifications,

    /** Live updates on Android 16 and Live Activities on iPhone and iPad: download progress in the status bar and on the lock screen. */
    LiveUpdates,

    /** Work while the app is closed: update checks and downloads (battery use on Android, Background App Refresh on Apple). */
    Background,

    /** Installing a new version from inside the app (only the GitHub APK build of Android does). */
    InstallUpdates,

    /** Downloads and updates away from Wi-Fi (the Mobile Data switch of the app on iPhone and iPad). */
    MobileData,

    /** The folder the reader chose for saved chapters. */
    DownloadFolder,

    /** The reader's iCloud account, which iCloud Sync and backups keep their files in. */
    ICloud,

    /** The fingerprint, face or Touch ID that App Lock can use instead of the PIN. */
    Biometrics,

    /** Adding a page to the photos with Save Image. */
    Photos,

    /** Taking a photo to use as a cover. */
    Camera,
}

/** What the system says about one permission. */
public enum class PermissionStatus {
    /** On: the app can use it now. */
    Granted,

    /** The system has not asked the reader yet, so the app can ask. */
    NotAsked,

    /** Refused, or switched off in the system's settings. */
    Denied,

    /** On, but held back: the phone optimizes the app's battery use. */
    Limited,

    /** A rule the reader cannot change here (parental controls, a managed device) forbids it. */
    Restricted,

    /** Needs something set up first: no fingerprint enrolled, no iCloud account, a folder that cannot be opened. */
    NotReady,
}

/** The one thing a row can offer the reader to do about its permission. */
public enum class PermissionAction {
    /** The permission is on, or nothing the reader does here would change it. */
    NoAction,

    /** Shows the system's own question. */
    Allow,

    /** Opens the page of the system's settings where the reader changes it. */
    OpenSettings,

    /** Opens the page where the reader picks the downloads folder again. */
    ChooseFolder,
}

/** The color family of a status chip. Each platform paints its own colors for it. */
public enum class PermissionTone {
    Good,
    Caution,
    Bad,
    Neutral,
}

/** One permission as the platform read it: its [status], and what the system lets the app do about it. */
public data class PermissionReport(
    val id: PermissionId,
    val status: PermissionStatus,
    /** The system will show its own question if the app asks now. */
    val canPrompt: Boolean = false,
    /** There is a page of the system's settings to send the reader to. */
    val canOpenSettings: Boolean = false,
)

/**
 * What the Permissions page asks of the platform: the state of each permission, the system's question, and the system's settings. A
 * permission the platform or the OS version lacks, or that does not apply right now, is left out of [check], so its row is not drawn.
 */
public interface PermissionsPlatform {
    /** Reads the permissions of this device. Never throws: a permission that cannot be read is left out. */
    public suspend fun check(): List<PermissionReport>

    /** Shows the system's question for [id] and returns once answered, with whether [id] is allowed. False at once if it cannot ask. */
    public suspend fun request(id: PermissionId): Boolean

    /** Opens the page of the system's settings where [id] can be changed. */
    public fun openSettings(id: PermissionId)
}

/** The platform that does nothing: a graph with no permissions page to fill, and a test. */
public object NoPermissionsPlatform : PermissionsPlatform {
    override suspend fun check(): List<PermissionReport> = emptyList()

    override suspend fun request(id: PermissionId): Boolean = false

    override fun openSettings(id: PermissionId): Unit = Unit
}
