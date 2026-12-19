package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.FrameRateSettings

internal class DataStoreFrameRatePreferences(
    private val store: DataStore<Preferences>,
) : FrameRatePreferences {
    // Other keys share this file, so without this an unrelated write would wake every screen.
    override val settings: Flow<FrameRateSettings> = store.data.map { FrameRateSettings.decode(it[KEY]) }.distinctUntilChanged()

    override suspend fun update(change: (FrameRateSettings) -> FrameRateSettings) {
        store.edit { it[KEY] = change(FrameRateSettings.decode(it[KEY])).encode() }
    }

    private companion object {
        val KEY = stringPreferencesKey("frame_rate_settings")
    }
}
