package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.account.AccountSyncSettings

/** The account's automatic sync choices: whether read marks go and come on their own, and how far the marks of other devices have come. */
public interface AccountSyncPreferences {
    public val settings: Flow<AccountSyncSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (AccountSyncSettings) -> AccountSyncSettings)

    /** The settings as they are now. */
    public suspend fun current(): AccountSyncSettings
}

internal class DataStoreAccountSyncPreferences(
    private val store: DataStore<Preferences>,
) : AccountSyncPreferences {
    override val settings: Flow<AccountSyncSettings> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (AccountSyncSettings) -> AccountSyncSettings) {
        store.edit { preferences ->
            val next = change(read(preferences))
            preferences[AUTO] = next.auto
            next.readCursorEpochMillis?.let { preferences[CURSOR] = it } ?: preferences.remove(CURSOR)
            next.cursorOwner?.let { preferences[OWNER] = it } ?: preferences.remove(OWNER)
            next.pendingMarks?.let { preferences[PENDING] = it } ?: preferences.remove(PENDING)
        }
    }

    override suspend fun current(): AccountSyncSettings = settings.first()

    private fun read(preferences: Preferences): AccountSyncSettings =
        AccountSyncSettings(
            auto = preferences[AUTO] ?: true,
            readCursorEpochMillis = preferences[CURSOR],
            cursorOwner = preferences[OWNER],
            pendingMarks = preferences[PENDING],
        )

    private companion object {
        val AUTO = booleanPreferencesKey("account_sync_auto")
        val CURSOR = longPreferencesKey("account_sync_read_cursor")
        val OWNER = stringPreferencesKey("account_sync_cursor_owner")
        val PENDING = stringPreferencesKey("account_sync_pending_marks")
    }
}
