package moe.boundless.feature.settings.updates

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.core.preferences.UpdatePreferences

/**
 * What the app knows about a newer release, for the whole process (the Flutter `GithubUpdateChecker.instance`). The launch check and
 * the check a reader asks for both land here, so the banner and the About row agree. It lives as long as the process.
 */
public class UpdateCenter internal constructor(
    private val checker: ReleaseChecker,
    private val preferences: UpdatePreferences,
    dispatchers: DispatcherProvider,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val mutableAvailable = MutableStateFlow<UpdateInfo?>(null)

    /** The newest release found that is newer than the running one, or null before a check finds one. */
    public val available: StateFlow<UpdateInfo?> = mutableAvailable.asStateFlow()

    /** [available] unless the reader dismissed that version's banner. The About row keeps showing the update either way. */
    public val banner: StateFlow<UpdateInfo?> =
        combine(mutableAvailable, preferences.dismissedVersion) { update, dismissed -> update?.takeIf { it.version != dismissed } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    private val launched = MutableStateFlow(false)

    /** The silent check at launch: it runs once per process and a second call does nothing. */
    public suspend fun checkAtLaunch(currentVersion: String) {
        if (launched.compareAndSet(expect = false, update = true)) check(currentVersion)
    }

    /** Checks for a newer release of [currentVersion] and remembers what it finds. */
    public suspend fun check(currentVersion: String): UpdateCheckResult {
        val result = checker.check(currentVersion)
        if (result.status == AppUpdateStatus.Available) mutableAvailable.value = result.update
        return result
    }

    /** Hides the banner for [version] from now on. */
    public suspend fun dismiss(version: String) {
        preferences.dismiss(version)
    }
}
