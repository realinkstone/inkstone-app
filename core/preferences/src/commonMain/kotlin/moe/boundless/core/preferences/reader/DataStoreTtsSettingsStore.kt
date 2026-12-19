package moe.boundless.core.preferences.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.tts.TtsSettings

/** [TtsSettingsStore] over the app's DataStore: the settings are one JSON string under one key. */
internal class DataStoreTtsSettingsStore(
    private val store: DataStore<Preferences>,
) : TtsSettingsStore {
    override val settings: Flow<TtsSettings> = store.data.map { TtsSettingsJson.decode(it[KEY]) }.distinctUntilChanged()

    override suspend fun update(change: (TtsSettings) -> TtsSettings) {
        store.edit { preferences ->
            val current = TtsSettingsJson.decode(preferences[KEY])
            val next = change(current)
            if (next != current) preferences[KEY] = TtsSettingsJson.encode(next)
        }
    }

    companion object {
        val KEY = stringPreferencesKey("tts_settings_v1")
    }
}
