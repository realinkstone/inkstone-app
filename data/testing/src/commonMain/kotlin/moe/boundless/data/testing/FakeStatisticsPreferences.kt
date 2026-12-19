package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.library.StatisticsSettings
import moe.boundless.core.preferences.StatisticsPreferences

/** [StatisticsPreferences] a test reads and fills in memory. */
public class FakeStatisticsPreferences(
    initial: StatisticsSettings = StatisticsSettings(),
) : StatisticsPreferences {
    private val current = MutableStateFlow(initial)

    override val settings: Flow<StatisticsSettings> = current

    override suspend fun update(change: (StatisticsSettings) -> StatisticsSettings) {
        current.value = change(current.value)
    }
}
