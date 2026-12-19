package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.migration.MigrationOptions

internal class DataStoreMigrationPreferences(
    private val store: DataStore<Preferences>,
) : MigrationPreferences {
    override val options: Flow<MigrationOptions> = store.data.map { read(it) }.distinctUntilChanged()

    override suspend fun update(change: (MigrationOptions) -> MigrationOptions) {
        store.edit { prefs ->
            val next = change(read(prefs))
            prefs[DEEP_SEARCH] = next.deepSearch
            prefs[CARRY_PROGRESS] = next.carryReadProgress
            prefs[CARRY_HISTORY] = next.carryHistory
            prefs[CARRY_TRACKERS] = next.carryTrackerLinks
            prefs[CARRY_COVER] = next.carryCustomCover
        }
    }

    override suspend fun current(): MigrationOptions = options.first()

    private fun read(prefs: Preferences): MigrationOptions {
        val defaults = MigrationOptions()
        return MigrationOptions(
            deepSearch = prefs[DEEP_SEARCH] ?: defaults.deepSearch,
            carryReadProgress = prefs[CARRY_PROGRESS] ?: defaults.carryReadProgress,
            carryHistory = prefs[CARRY_HISTORY] ?: defaults.carryHistory,
            carryTrackerLinks = prefs[CARRY_TRACKERS] ?: defaults.carryTrackerLinks,
            carryCustomCover = prefs[CARRY_COVER] ?: defaults.carryCustomCover,
        )
    }

    private companion object {
        val DEEP_SEARCH = booleanPreferencesKey("migration_deep_search")
        val CARRY_PROGRESS = booleanPreferencesKey("migration_carry_read_progress")
        val CARRY_HISTORY = booleanPreferencesKey("migration_carry_history")
        val CARRY_TRACKERS = booleanPreferencesKey("migration_carry_tracker_links")
        val CARRY_COVER = booleanPreferencesKey("migration_carry_custom_cover")
    }
}
