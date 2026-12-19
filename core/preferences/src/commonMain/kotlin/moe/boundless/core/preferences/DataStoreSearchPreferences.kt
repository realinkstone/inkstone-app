package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings

internal class DataStoreSearchPreferences(
    private val store: DataStore<Preferences>,
) : SearchPreferences {
    // Other keys share this file, so without this an unrelated write would restart a search.
    override val settings: Flow<SearchSettings> = store.data.map { it.toSearchSettings() }.distinctUntilChanged()

    override suspend fun update(change: (SearchSettings) -> SearchSettings) {
        store.edit { preferences ->
            val current = preferences.toSearchSettings()
            val next = change(current)
            if (next != current) preferences.write(next)
        }
    }

    private fun Preferences.toSearchSettings(): SearchSettings {
        val defaults = SearchSettings()
        return SearchSettings(
            saveHistory = this[SAVE_HISTORY] ?: defaults.saveHistory,
            matchScope = SearchMatchScope.ofStoredName(this[MATCH_SCOPE]),
            contentKind = SearchContentKind.ofStoredName(this[CONTENT_KIND]),
            hideEmptySources = this[HIDE_EMPTY_SOURCES] ?: defaults.hideEmptySources,
            excludedSourceIds = this[EXCLUDED_SOURCES] ?: defaults.excludedSourceIds,
            alternateNames = this[ALTERNATE_NAMES] ?: defaults.alternateNames,
        )
    }

    private fun MutablePreferences.write(settings: SearchSettings) {
        this[SAVE_HISTORY] = settings.saveHistory
        this[MATCH_SCOPE] = settings.matchScope.storedName
        this[CONTENT_KIND] = settings.contentKind.storedName
        this[HIDE_EMPTY_SOURCES] = settings.hideEmptySources
        this[EXCLUDED_SOURCES] = settings.excludedSourceIds
        this[ALTERNATE_NAMES] = settings.alternateNames
    }

    private companion object {
        val SAVE_HISTORY = booleanPreferencesKey("search_save_history")
        val MATCH_SCOPE = stringPreferencesKey("search_match_scope")
        val CONTENT_KIND = stringPreferencesKey("search_content_kind")
        val HIDE_EMPTY_SOURCES = booleanPreferencesKey("search_hide_empty_sources")
        val EXCLUDED_SOURCES = stringSetPreferencesKey("search_excluded_sources")
        val ALTERNATE_NAMES = booleanPreferencesKey("search_alternate_names")
    }
}
