package moe.boundless.data.sources.install

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.preferences.AppPreferences

/**
 * The update check an app starts a few seconds after launch, so it never sits on the path to the first screen. It runs the
 * sweep of [SourceInstaller.checkForUpdates] only while the reader keeps "Update sources on launch" on, which is what the
 * Settings switch controls. The app root starts it on a background scope and ignores the returned result: what the sweep
 * changed is kept as a [LaunchReport] until the reader dismisses it on the Sources screen, so an update that widened a
 * source's allowed hosts is never lost behind a later manual "up to date".
 */
public class LaunchUpdateSweep internal constructor(
    private val preferences: AppPreferences,
    private val installer: SourceInstaller,
) : LaunchReports {
    override val report: Flow<LaunchReport?> =
        preferences.pendingLaunchReport.map { text -> text?.let(::decodeLaunchReport) }

    override suspend fun dismiss() {
        preferences.setPendingLaunchReport(null)
    }

    /** The sweep's result, or null when the reader turned the check off. */
    public suspend fun runIfEnabled(): UpdateSweepResult? {
        if (!preferences.autoUpdateSourcesOnLaunch.first()) return null
        val result = installer.checkForUpdates()
        keep(result)
        return result
    }

    private suspend fun keep(result: UpdateSweepResult) {
        val fresh = result.toLaunchReport() ?: return
        val pending = preferences.pendingLaunchReport.first()?.let(::decodeLaunchReport)
        preferences.setPendingLaunchReport((pending?.plus(fresh) ?: fresh).encode())
    }
}
