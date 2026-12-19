package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Whether reading activity is shown on Discord (the Flutter `DiscordPresenceStore`). On by default, as in the Flutter app: what the
 * reader opens, with its cover, is visible to every Discord friend while it is on, so the Settings row says so and turns it off.
 * Kept on this device and never carried in a backup.
 */
public interface DiscordPresencePreferences {
    public val enabled: Flow<Boolean>

    public suspend fun setEnabled(enabled: Boolean)
}

internal class DataStoreDiscordPresencePreferences(
    private val store: DataStore<Preferences>,
) : DiscordPresencePreferences {
    override val enabled: Flow<Boolean> = store.data.map { it[ENABLED] ?: true }.distinctUntilChanged()

    override suspend fun setEnabled(enabled: Boolean) {
        store.edit { it[ENABLED] = enabled }
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("discord_presence_enabled")
    }
}
