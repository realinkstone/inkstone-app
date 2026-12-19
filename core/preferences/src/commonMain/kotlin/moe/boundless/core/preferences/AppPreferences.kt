package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** The reader's small settings, typed. Each one is a flow to observe and a suspending function to change. */
public interface AppPreferences {
    /** The repository the sources screen last loaded successfully, or null on a fresh install. */
    public val lastRepoUrl: Flow<String?>

    /** Remembers the repository the sources screen loaded last. */
    public suspend fun setLastRepoUrl(url: String)

    /**
     * Whether installed sources are checked for updates each time the app starts. On until the reader turns it off. The
     * defaults here describe preferences that keep nothing, so a test double that only cares about [lastRepoUrl] stays
     * as it is; the real store overrides both.
     */
    public val autoUpdateSourcesOnLaunch: Flow<Boolean> get() = flowOf(true)

    /** Turns the check at launch on or off. The default keeps nothing. */
    public suspend fun setAutoUpdateSourcesOnLaunch(enabled: Boolean) {}

    /**
     * What the silent update at launch changed and the reader has not seen yet, as text its owner (`LaunchUpdateSweep`)
     * wrote, or null. Kept on disk so a source that gained host access is still reported after the app was closed before
     * the Sources screen was opened. Same default as above: a double that keeps nothing reports none.
     */
    public val pendingLaunchReport: Flow<String?> get() = flowOf(null)

    /** Replaces the pending report, or clears it with null. */
    public suspend fun setPendingLaunchReport(report: String?) {}
}
