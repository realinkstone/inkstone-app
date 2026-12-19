package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Whether the reader turned push notifications on for this device. Off until they do, and device local. */
public interface PushPreferences {
    public val enabled: Flow<Boolean>

    public suspend fun setEnabled(on: Boolean)

    /** The choice as it is now, for a service that wakes while no screen is open. */
    public suspend fun isEnabled(): Boolean
}

internal class DataStorePushPreferences(
    private val store: DataStore<Preferences>,
) : PushPreferences {
    override val enabled: Flow<Boolean> = store.data.map { it[ENABLED] ?: false }.distinctUntilChanged()

    override suspend fun setEnabled(on: Boolean) {
        store.edit { it[ENABLED] = on }
    }

    override suspend fun isEnabled(): Boolean = enabled.first()

    private companion object {
        val ENABLED = booleanPreferencesKey("push_enabled")
    }
}
