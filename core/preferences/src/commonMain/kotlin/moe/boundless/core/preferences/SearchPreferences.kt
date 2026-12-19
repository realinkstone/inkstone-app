package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.search.SearchSettings

/**
 * How the Search tab searches (the Flutter `SearchPreferencesStore`). One typed value, written like the other settings:
 * `update { it.copy(matchScope = SearchMatchScope.Title) }`. A name this build does not know reads as its default.
 */
public interface SearchPreferences {
    /** The settings now and after every change. A fresh install is `SearchSettings()`. */
    public val settings: Flow<SearchSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (SearchSettings) -> SearchSettings)
}

/**
 * The queries the Search tab ran, newest first (the Flutter `SearchHistoryStore`). Device local: no backup or snapshot carries
 * them. The list rules (dedupe ignoring case, the cap, the typing rule) are `RecentSearches` in `core/model`.
 */
public interface SearchHistory {
    /** The queries now and after every change, newest first, at most `RecentSearches.MAX`. */
    public val recent: Flow<List<String>>

    /** Keeps [query] first by the rules of `RecentSearches.remember`. [typing] is true for a search the debounce started. */
    public suspend fun remember(
        query: String,
        typing: Boolean = false,
    )

    /** Forgets [query]. */
    public suspend fun remove(query: String)

    /** Forgets every query. */
    public suspend fun clear()
}
