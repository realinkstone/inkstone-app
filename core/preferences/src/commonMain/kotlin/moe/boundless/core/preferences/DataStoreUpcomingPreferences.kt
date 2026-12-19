package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.UpcomingSettings

internal class DataStoreUpcomingPreferences(
    private val store: DataStore<Preferences>,
) : UpcomingPreferences {
    // Other keys share this file, so without this an unrelated write would wake the tab.
    override val settings: Flow<UpcomingSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override suspend fun update(change: (UpcomingSettings) -> UpcomingSettings) {
        store.edit { preferences ->
            val current = preferences.toSettings()
            val next = change(current)
            if (next != current) preferences[KEY] = UpcomingSettingsJson.encode(next)
        }
    }

    private fun Preferences.toSettings(): UpcomingSettings = UpcomingSettingsJson.decode(this[KEY])

    private companion object {
        val KEY = stringPreferencesKey("upcoming_settings")
    }
}
