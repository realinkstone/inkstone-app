package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.HistorySortOrder

internal class DataStoreHistoryPreferences(
    private val store: DataStore<Preferences>,
) : HistoryPreferences {
    // Other keys share this file, so without this an unrelated write would refresh History.
    override val settings: Flow<HistorySettings> = store.data.map { it.toHistorySettings() }.distinctUntilChanged()

    override suspend fun update(change: (HistorySettings) -> HistorySettings) {
        // The change is applied to the value read inside the edit, so two writers of different fields cannot lose each other's.
        store.edit { preferences ->
            val current = preferences.toHistorySettings()
            val next = change(current)
            preferences.setIfChanged(SORT_ORDER, current.sortOrder.name, next.sortOrder.name)
            preferences.setIfChanged(GROUP_BY_DATE, current.groupByDate, next.groupByDate)
            preferences.setIfChanged(OPEN_DOWNLOADED_OFFLINE, current.openDownloadedWhenOffline, next.openDownloadedWhenOffline)
        }
    }

    private fun Preferences.toHistorySettings(): HistorySettings {
        val defaults = HistorySettings()
        val stored = StoredValues(this)
        return HistorySettings(
            sortOrder = stored.enum(SORT_ORDER, HistorySortOrder.entries, defaults.sortOrder),
            groupByDate = stored.flag(GROUP_BY_DATE, defaults.groupByDate),
            openDownloadedWhenOffline = stored.flag(OPEN_DOWNLOADED_OFFLINE, defaults.openDownloadedWhenOffline),
        )
    }

    private companion object {
        val SORT_ORDER = stringPreferencesKey("history_sort_order")
        val GROUP_BY_DATE = booleanPreferencesKey("history_group_by_date")
        val OPEN_DOWNLOADED_OFFLINE = booleanPreferencesKey("history_open_downloaded_when_offline")
    }
}
