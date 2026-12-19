package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * Holds a push to the trackers back while the Source Safety switch "Pause Tracker and Cloud Progress" is on and incognito is in effect
 * for the title: the switch is on, or the title's source reads in incognito always. A push held back is not retried later.
 */
internal class IncognitoPushPause(
    private val incognito: IncognitoSession,
    preferences: SourceSafetyPreferences,
    installed: InstalledSourceRepository,
    scope: CoroutineScope,
) {
    @kotlin.concurrent.Volatile
    private var pauseSwitch = true

    @kotlin.concurrent.Volatile
    private var alwaysIncognito: Set<String> = emptySet()

    init {
        scope.launch { preferences.settings.collect { pauseSwitch = it.pauseTrackersWhileIncognito } }
        scope.launch {
            installed.installed.collect { sources ->
                alwaysIncognito =
                    sources.filter { it.alwaysIncognito }.map { it.id }.toSet()
            }
        }
    }

    /** Whether a push for [series] is held back now. */
    fun isPaused(series: SeriesRef): Boolean = pauseSwitch && (incognito.active.value || series.sourceId in alwaysIncognito)
}
