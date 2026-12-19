package moe.boundless.feature.settings.appearance

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.preferences.AppearancePreferences

/**
 * Resolves the look the whole app draws with, from the stored [AppearancePreferences] and the OS state in the
 * [LookEnvironmentHub], and publishes it as [look]. The app root calls [start] once at launch and every screen reads [look]
 * (Compose collects it, Swift watches it), so a change to a setting or to the OS restyles everything at once.
 *
 * It lives as long as the process, on its own scope, so no screen closing ends it. A failing store is logged and leaves the
 * last good look in place; nothing here throws.
 */
public class LookService internal constructor(
    private val preferences: AppearancePreferences,
    private val hub: LookEnvironmentHub,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val started = MutableStateFlow(false)
    private val mutableLook = MutableStateFlow(ResolvedLook.Default)

    /** The look now and after every change that alters it. [ResolvedLook.Default] until [start] has read the settings. */
    public val look: StateFlow<ResolvedLook> = mutableLook.asStateFlow()

    /**
     * Stores the first run settings of [platform] when nothing is stored yet, then follows the settings and the hub. Returns at
     * once; the work runs on the service's own scope. A second call does nothing.
     */
    public fun start(platform: LookPlatform) {
        if (!started.compareAndSet(expect = false, update = true)) return
        hub.adopt(platform)
        scope.launch {
            guarded("first run") { preferences.ensureFirstRun(platform) }
            launch { guarded("system accent cache") { cacheSystemAccent() } }
            guarded("look") { publishLooks() }
        }
    }

    private suspend fun publishLooks() {
        combine(preferences.settings, hub.environment) { settings, environment ->
            LookResolver.resolve(settings.copy(finish = ChromeFinish.Glass), effectiveEnvironment(environment, settings))
        }.distinctUntilChanged().collect { mutableLook.value = it }
    }

    // Keeps the last OS color on disk (the Flutter systemAccentSeed), so a cold start shows the Wallpaper accent at once.
    private suspend fun cacheSystemAccent() {
        hub.environment
            .map { if (it.platform.offersWallpaperAccent) it.systemAccentSeed else null }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { seed -> guarded("system accent write") { preferences.update { it.copy(systemAccentSeed = seed) } } }
    }

    private suspend fun guarded(
        what: String,
        block: suspend () -> Unit,
    ) = runDetached(onFailure = { errorLog.record("The look service could not do its $what: ${it.message ?: it}") }, block = block)
}
