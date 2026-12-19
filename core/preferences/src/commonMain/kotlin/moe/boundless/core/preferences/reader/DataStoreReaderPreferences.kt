package moe.boundless.core.preferences.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.reader.ReaderSettings

/** [ReaderPreferences] over the app's DataStore: the whole document is one JSON string under one key. */
internal class DataStoreReaderPreferences(
    private val store: DataStore<Preferences>,
) : ReaderPreferences {
    // Other keys share this file, so without this an unrelated write would wake every reader.
    override val settings: Flow<ReaderSettings> = store.data.map { ReaderSettingsJson.decode(it[KEY]) }.distinctUntilChanged()

    override suspend fun update(change: (ReaderSettings) -> ReaderSettings) {
        store.edit { preferences ->
            val current = ReaderSettingsJson.decode(preferences[KEY])
            val next = change(current)
            if (next != current) preferences[KEY] = ReaderSettingsJson.encode(next)
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("reading_preferences_store_v1")
    }
}
