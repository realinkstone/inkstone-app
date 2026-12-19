package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.core.preferences.UpcomingPreferences

/** In-memory [UpcomingPreferences]. */
public class FakeUpcomingPreferences(
    initial: UpcomingSettings = UpcomingSettings(),
) : UpcomingPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<UpcomingSettings> = state

    /** The settings now, for a test to read without collecting. */
    public val current: UpcomingSettings get() = state.value

    override suspend fun update(change: (UpcomingSettings) -> UpcomingSettings) {
        state.value = change(state.value)
    }
}
