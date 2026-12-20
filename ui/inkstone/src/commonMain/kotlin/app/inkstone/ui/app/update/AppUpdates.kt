package app.inkstone.ui.app.update

import kotlinx.coroutines.flow.StateFlow

/** Where Inkstone's own update stands. */
public sealed interface AppUpdateState {
    /** Nothing to report yet. */
    public data object Idle : AppUpdateState

    /** Asking GitHub for the newest release. */
    public data object Checking : AppUpdateState

    /** The running version is the newest one. */
    public data object UpToDate : AppUpdateState

    /** A newer version is out but was not downloaded on its own, for the [reason] given. Check now downloads it. */
    public data class Waiting(
        val version: String,
        val reason: String,
    ) : AppUpdateState

    /** The newer [version] is downloading; [progress] runs from 0 to 1, or is null while the size is unknown. */
    public data class Downloading(
        val version: String,
        val progress: Float?,
    ) : AppUpdateState

    /** The newer [version] is downloaded and verified. [notesUrl] is its release page; [note] says what happened on the last press. */
    public data class Ready(
        val version: String,
        val notesUrl: String,
        val note: String? = null,
    ) : AppUpdateState

    /** The installer is starting and Inkstone is about to close. */
    public data class Installing(
        val version: String,
    ) : AppUpdateState

    /** The last check or download did not work out. */
    public data class Failed(
        val message: String,
    ) : AppUpdateState
}

/** What the update button does on this device, which decides its words. */
public enum class UpdateAction {
    /** Inkstone closes, the update goes in, and Inkstone opens again (Windows, macOS). */
    Restart,

    /** The system installer opens the package and asks for a password (Linux). */
    OpenInstaller,

    /** The disk image opens, to drag the new Inkstone over the old one (a Mac where the app's folder is read only). */
    OpenDiskImage,

    /** The system asks to confirm the update (Android). */
    Install,
}

/**
 * Inkstone's own updates on this device: checked quietly after launch and every few hours, downloaded and verified in the
 * background, and installed only when the person presses the button.
 */
public interface AppUpdates {
    /** The version that runs now. */
    public val currentVersion: String

    /** What the button does here. */
    public val action: UpdateAction

    public val state: StateFlow<AppUpdateState>

    /** True once the person chose Later: the ready card stays away until the next launch. */
    public val postponed: StateFlow<Boolean>

    /** Checks now, and downloads a newer version straight away. */
    public fun checkNow()

    /** Installs the verified update, which on Windows and macOS closes Inkstone and opens it again. */
    public fun installAndRestart()

    /** Puts the ready card away until the next launch. */
    public fun later()
}
