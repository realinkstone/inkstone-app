package moe.boundless.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.search.RecentSearches

internal class DataStoreSearchHistory(
    private val store: DataStore<Preferences>,
) : SearchHistory {
    override val recent: Flow<List<String>> = store.data.map { it.toRecent() }.distinctUntilChanged()

    override suspend fun remember(
        query: String,
        typing: Boolean,
    ) {
        store.edit { it.write(RecentSearches.remember(it.toRecent(), query, typing)) }
    }

    override suspend fun remove(query: String) {
        store.edit { it.write(RecentSearches.remove(it.toRecent(), query)) }
    }

    override suspend fun clear() {
        store.edit { it.remove(RECENT) }
    }

    private fun Preferences.toRecent(): List<String> = RecentSearches.normalized(this[RECENT]?.split(SEPARATOR))

    private fun MutablePreferences.write(recent: List<String>) {
        if (recent.isEmpty()) remove(RECENT) else this[RECENT] = recent.joinToString(SEPARATOR)
    }

    private companion object {
        // A control character, so a query a reader typed or pasted can hold any text a comma or a line break would split.
        const val SEPARATOR = "\u001F"
        val RECENT = stringPreferencesKey("search_recent_queries")
    }
}
