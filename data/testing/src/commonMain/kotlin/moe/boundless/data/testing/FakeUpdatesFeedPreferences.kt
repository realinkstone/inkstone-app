package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.library.UpdatesFeedSettings
import moe.boundless.core.preferences.UpdatesFeedPreferences

/** [UpdatesFeedPreferences] a test reads and fills in memory. */
public class FakeUpdatesFeedPreferences(
    initial: UpdatesFeedSettings = UpdatesFeedSettings(),
) : UpdatesFeedPreferences {
    private val options = MutableStateFlow(initial)
    private val cleared = MutableStateFlow(0L)

    override val settings: Flow<UpdatesFeedSettings> = options

    override val clearedAt: Flow<Long> = cleared

    override suspend fun update(change: (UpdatesFeedSettings) -> UpdatesFeedSettings) {
        options.value = change(options.value).let { it.copy(limit = UpdatesFeedSettings.limitOf(it.limit)) }
    }

    override suspend fun clear(nowEpochMillis: Long) {
        cleared.value = nowEpochMillis
    }
}
