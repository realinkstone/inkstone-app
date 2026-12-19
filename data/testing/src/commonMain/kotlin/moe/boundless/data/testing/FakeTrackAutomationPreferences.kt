package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.preferences.TrackAutomationPreferences

/** [TrackAutomationPreferences] a test reads and fills in memory. */
public class FakeTrackAutomationPreferences(
    initial: TrackAutomationSettings = TrackAutomationSettings(),
) : TrackAutomationPreferences {
    private val current = MutableStateFlow(initial)

    override val settings: Flow<TrackAutomationSettings> = current

    override suspend fun update(change: (TrackAutomationSettings) -> TrackAutomationSettings) {
        current.value = change(current.value)
    }
}
