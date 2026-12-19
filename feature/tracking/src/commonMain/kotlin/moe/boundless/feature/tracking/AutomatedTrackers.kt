package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.preferences.TrackAutomationPreferences

/**
 * The trackers whose status Auto Update Status owns, kept where the service can ask without suspending: a finished chapter then
 * pushes progress only and leaves the status to the rules.
 */
internal class AutomatedTrackers(
    preferences: TrackAutomationPreferences,
    scope: CoroutineScope,
) {
    private val on = MutableStateFlow<Set<TrackerId>>(emptySet())

    init {
        scope.launch { preferences.settings.collect { on.value = it.autoStatus } }
    }

    fun isOn(tracker: TrackerId): Boolean = tracker in on.value
}
