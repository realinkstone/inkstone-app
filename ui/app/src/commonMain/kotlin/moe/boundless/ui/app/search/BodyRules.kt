package moe.boundless.ui.app.search

import androidx.compose.runtime.Immutable
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchUiState

/** What fills the area under the field. */
@Immutable
internal sealed interface SearchBody {
    /** A full screen state for [reason]: no sources, none to ask, nothing matched, or every source failed. */
    data class Message(
        val reason: SearchEmptyReason,
    ) : SearchBody

    /** Nothing has answered yet: the wait, naming the sources that are out. */
    data class Searching(
        val names: List<String>,
    ) : SearchBody

    /** No search is on screen: the invitation to type. */
    data object Invitation : SearchBody

    /** At least one source has results: the grid. */
    data object Results : SearchBody
}

/** Where the Recent panel sits. */
internal enum class RecentPlace {
    Hidden,

    /** Above a state, tall enough for a few rows, which scroll. */
    Capped,

    /** Alone on the screen: the idle tab with saved searches has nothing else to show. */
    Fills,
}

/** Where the "In your library" panel sits. */
internal enum class SuggestionsPlace {
    Hidden,

    /** Above a full screen state. */
    Above,

    /** The first item of the results grid, so it scrolls away with them. */
    InGrid,
}

/** The three parts of the tab under the field. */
@Immutable
internal data class SearchLayout(
    val body: SearchBody,
    val recent: RecentPlace,
    val suggestions: SuggestionsPlace,
)

/** Decides what the tab shows for a state and for whether the field has text. */
internal object BodyRules {
    /**
     * The body for [state]. [typed] is whether the field has text, taken from the view and not from the state, so clearing the
     * field drops the old results at once instead of when the holder catches up. A source problem outranks everything; then
     * results, then the wait, then the other reasons.
     */
    fun bodyOf(
        state: SearchUiState,
        typed: Boolean,
    ): SearchBody {
        val reason = state.emptyReason
        return when {
            reason == SearchEmptyReason.NoSourcesInstalled || reason == SearchEmptyReason.NoSourcesToSearch -> SearchBody.Message(reason)
            !typed || state.phase == SearchPhase.Idle -> SearchBody.Invitation
            state.sections.isNotEmpty() -> SearchBody.Results
            state.phase == SearchPhase.Searching -> SearchBody.Searching(state.pendingSourceNames)
            reason != null -> SearchBody.Message(reason)
            else -> SearchBody.Invitation
        }
    }

    /** The body and the two panels for [state]. */
    fun layoutOf(
        state: SearchUiState,
        typed: Boolean,
    ): SearchLayout {
        val body = bodyOf(state, typed)
        val recent =
            when {
                typed || state.recent.isEmpty() -> RecentPlace.Hidden
                body == SearchBody.Invitation -> RecentPlace.Fills
                else -> RecentPlace.Capped
            }
        val suggestions =
            when {
                !typed || state.librarySuggestions.isEmpty() -> SuggestionsPlace.Hidden
                body == SearchBody.Results -> SuggestionsPlace.InGrid
                else -> SuggestionsPlace.Above
            }
        return SearchLayout(body, recent, suggestions)
    }

    /** The names of the sources a search asks, as the options list them: switched on for search and not skipped by Type. */
    fun askedNames(state: SearchUiState): List<String> =
        state.options.sources
            .filter { it.enabledForSearch && !it.skippedByType }
            .map { it.name }

    /** The line under the name of the tab for [body]: how many results from how many sources, or nothing before there are any. */
    fun summaryOf(
        state: SearchUiState,
        body: SearchBody,
    ): SearchLabel? {
        if (body != SearchBody.Results) return null
        val results = state.sections.sumOf { it.resultCount }
        if (results <= 0) return null
        return LabelRules.summary(results, state.sections.count { it.resultCount > 0 })
    }
}
