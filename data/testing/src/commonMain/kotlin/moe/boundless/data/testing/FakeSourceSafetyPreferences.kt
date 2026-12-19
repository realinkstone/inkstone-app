package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.security.SourceSafetySettings
import moe.boundless.core.preferences.SourceSafetyPreferences

/** [SourceSafetyPreferences] in memory, for tests. */
public class FakeSourceSafetyPreferences(
    initial: SourceSafetySettings = SourceSafetySettings(),
) : SourceSafetyPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<SourceSafetySettings> = state

    /** The settings now. */
    public val now: SourceSafetySettings get() = state.value

    override suspend fun update(change: (SourceSafetySettings) -> SourceSafetySettings) {
        state.value = change(state.value)
    }
}
