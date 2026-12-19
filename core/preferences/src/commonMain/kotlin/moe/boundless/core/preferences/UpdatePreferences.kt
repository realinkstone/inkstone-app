package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What the reader did about an update notice. Kept on this device and never carried in a backup. */
public interface UpdatePreferences {
    /** The version whose banner the reader dismissed, or null. A newer release brings the banner back. */
    public val dismissedVersion: Flow<String?>

    /** Hides the banner for [version] from now on. */
    public suspend fun dismiss(version: String)
}

internal class DataStoreUpdatePreferences(
    private val store: DataStore<Preferences>,
) : UpdatePreferences {
    override val dismissedVersion: Flow<String?> = store.data.map { it[DISMISSED]?.takeIf(String::isNotBlank) }.distinctUntilChanged()

    override suspend fun dismiss(version: String) {
        store.edit { it[DISMISSED] = version }
    }

    private companion object {
        val DISMISSED = stringPreferencesKey("update_banner_dismissed_version")
    }
}
