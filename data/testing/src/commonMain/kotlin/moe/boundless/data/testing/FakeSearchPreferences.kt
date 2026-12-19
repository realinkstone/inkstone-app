package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.search.RecentSearches
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.core.preferences.SearchHistory
import moe.boundless.core.preferences.SearchPreferences

/** In-memory [SearchPreferences]. */
public class FakeSearchPreferences(
    initial: SearchSettings = SearchSettings(),
) : SearchPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<SearchSettings> = state

    /** The settings now, for a test to read without collecting. */
    public val current: SearchSettings get() = state.value

    override suspend fun update(change: (SearchSettings) -> SearchSettings) {
        state.value = change(state.value)
    }
}

/** In-memory [SearchHistory], with the same list rules as the stored one. */
public class FakeSearchHistory(
    initial: List<String> = emptyList(),
) : SearchHistory {
    private val state = MutableStateFlow(RecentSearches.normalized(initial))
    override val recent: Flow<List<String>> = state

    /** The queries now, for a test to read without collecting. */
    public val current: List<String> get() = state.value

    override suspend fun remember(
        query: String,
        typing: Boolean,
    ) {
        state.value = RecentSearches.remember(state.value, query, typing)
    }

    override suspend fun remove(query: String) {
        state.value = RecentSearches.remove(state.value, query)
    }

    override suspend fun clear() {
        state.value = emptyList()
    }
}
