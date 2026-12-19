package moe.boundless.feature.security.safety

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.data.library.IncognitoSession

/**
 * Turns Incognito on at launch when the reader asked to keep it on. Only the launch does this, once, so a restored backup never
 * flips the switch mid session. The root starts it once.
 */
public class LaunchIncognito internal constructor(
    private val preferences: SourceSafetyPreferences,
    private val incognito: IncognitoSession,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private var started = false

    /** Reads the setting and turns Incognito on if it says so. Returns at once; a second call does nothing. */
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            try {
                if (preferences.settings.first().keepIncognitoAtLaunch) incognito.set(true)
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("Keep Incognito at launch failed: ${failure.message}", LogLevel.Warning)
            }
        }
    }
}
