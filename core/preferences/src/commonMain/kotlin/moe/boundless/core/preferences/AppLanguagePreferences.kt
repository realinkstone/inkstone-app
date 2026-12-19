package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The language of the app's own words on Android and the desktop (iOS keeps its own). Device local; a fresh install follows the device. */
public interface AppLanguagePreferences {
    /** The chosen language tag, null for the device's. */
    public val language: Flow<String?>

    /** Saves [tag], or the device's own when null. */
    public suspend fun setLanguage(tag: String?)
}

internal class DataStoreAppLanguagePreferences(
    private val store: DataStore<Preferences>,
) : AppLanguagePreferences {
    override val language: Flow<String?> = store.data.map { it[KEY]?.ifBlank { null } }.distinctUntilChanged()

    override suspend fun setLanguage(tag: String?) {
        store.edit { if (tag == null) it.remove(KEY) else it[KEY] = tag }
    }

    private companion object {
        val KEY = stringPreferencesKey("app_language")
    }
}
