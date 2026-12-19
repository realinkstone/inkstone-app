package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.first

/** Where the import of the Flutter version's data stands on this device. */
public data class FlutterImportRecord(
    /** The data was brought over, or there was none to bring. */
    val done: Boolean = false,
    /** Starts that did not finish, so a broken store does not make every launch try again. */
    val attempts: Int = 0,
)

/** What the import of the Flutter app's data has done on this device. Device local, and never backed up. */
public interface FlutterImportPreferences {
    public suspend fun current(): FlutterImportRecord

    public suspend fun update(change: (FlutterImportRecord) -> FlutterImportRecord)
}

internal class DataStoreFlutterImportPreferences(
    private val store: DataStore<Preferences>,
) : FlutterImportPreferences {
    override suspend fun current(): FlutterImportRecord = read(store.data.first())

    override suspend fun update(change: (FlutterImportRecord) -> FlutterImportRecord) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[DONE] = next.done
            prefs[ATTEMPTS] = next.attempts
        }
    }

    private fun read(prefs: Preferences) = FlutterImportRecord(done = prefs[DONE] ?: false, attempts = prefs[ATTEMPTS] ?: 0)

    private companion object {
        val DONE = booleanPreferencesKey("flutter_import_done")
        val ATTEMPTS = intPreferencesKey("flutter_import_attempts")
    }
}
