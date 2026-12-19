package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.UpdatesFeedSettings

internal class DataStoreUpdatesFeedPreferences(
    private val store: DataStore<Preferences>,
) : UpdatesFeedPreferences {
    // Other keys share this file, so without this an unrelated write would refresh the feed.
    override val settings: Flow<UpdatesFeedSettings> = store.data.map { it.toSettings() }.distinctUntilChanged()

    override val clearedAt: Flow<Long> = store.data.map { it[CLEARED_AT] ?: 0L }.distinctUntilChanged()

    override suspend fun update(change: (UpdatesFeedSettings) -> UpdatesFeedSettings) {
        store.edit { preferences ->
            val current = preferences.toSettings()
            val next = change(current).let { it.copy(limit = UpdatesFeedSettings.limitOf(it.limit)) }
            if (next.limit != current.limit) preferences[LIMIT] = next.limit
            if (next.groupByDate != current.groupByDate) preferences[GROUP_BY_DATE] = next.groupByDate
        }
    }

    override suspend fun clear(nowEpochMillis: Long) {
        store.edit { it[CLEARED_AT] = nowEpochMillis }
    }

    private fun Preferences.toSettings(): UpdatesFeedSettings {
        val defaults = UpdatesFeedSettings()
        return UpdatesFeedSettings(
            limit = UpdatesFeedSettings.limitOf(this[LIMIT]),
            groupByDate = this[GROUP_BY_DATE] ?: defaults.groupByDate,
        )
    }

    private companion object {
        val LIMIT = intPreferencesKey("updates_feed_limit")
        val GROUP_BY_DATE = booleanPreferencesKey("updates_feed_group_by_date")
        val CLEARED_AT = longPreferencesKey("updates_feed_cleared_at")
    }
}
