package moe.boundless.feature.search

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings

/** Where the tab stands. */
public enum class SearchPhase {
    /** No search has run for the text in the field: the recent searches, or the invitation to type. */
    Idle,

    /** At least one source has not answered yet. */
    Searching,

    /** Every source has answered. */
    Done,
}

/** How far one source's answer has got. */
public enum class SourceSearchStatus {
    /** Queued behind the concurrency limit, or behind its own rate lane. */
    Waiting,

    /** The request is out. */
    Searching,

    Done,

    /** The source failed or timed out. A locked source is never asked, so it has no section. The rest of the results stand. */
    Failed,
}

/** One title in a source's results. It carries what a card draws and nothing else, like the Browse card. */
public data class SearchResultCard(
    /** The stable key of the lazy list within a section: the title's id in its source. */
    val mangaId: String,
    val title: String,
    val cover: ImageRef?,
    /** The content rules say blur and the reader has not tapped to reveal it. */
    val coverBlurred: Boolean,
    val chapterCount: Int?,
    val status: MangaStatus,
    /** The title's own rating, for the M or R badge. Null when the source declared none. */
    val rating: ContentRating?,
)

/** One source's block of the results, under a header that opens the source. */
public data class SearchSection(
    val sourceId: String,
    val sourceName: String,
    val iconUrl: String?,
    val status: SourceSearchStatus,
    /** The results the content rules show, best match first. Empty while the source has not answered or found nothing. */
    val results: List<SearchResultCard> = emptyList(),
    /** How many results the header counts: `results.size`, kept apart so a view need not count a list per redraw. */
    val resultCount: Int = results.size,
)

/** A source that could not answer, for the notice above the results. [message] is safe to show as written. */
public data class SearchFailure(
    val sourceId: String,
    val sourceName: String,
    val message: String,
)

/** Why the tab has no results to show. */
public enum class SearchEmptyReason {
    /** No source is installed: "Go to Sources". */
    NoSourcesInstalled,

    /** Sources are installed but every one is switched off, locked, or skipped by Type: "Search Options". */
    NoSourcesToSearch,

    /** Every source answered and none had a match. */
    NoResults,

    /** Every source failed: Retry. */
    AllSourcesFailed,
}

/** A saved title that matches what the reader is typing, suggested above the results. */
public data class LibrarySuggestion(
    val series: SeriesRef,
    val title: String,
    val sourceLabel: String,
    val cover: ImageRef?,
)

/** One installed source in the options, with the switch that keeps it out of search. */
public data class SearchSourceOption(
    val sourceId: String,
    val name: String,
    /** The reader has not switched it off for search. */
    val enabledForSearch: Boolean,
    /** The Type option leaves it out whatever the switch says; the row says "Skipped by Type". */
    val skippedByType: Boolean,
)

/** The Search Options sheet: the stored options, the sources they apply to, and how many searches are saved. */
public data class SearchOptionsState(
    val settings: SearchSettings = SearchSettings(),
    val sources: List<SearchSourceOption> = emptyList(),
    val savedSearchCount: Int = 0,
)

/** Where the Search tab asks the navigation layer to go. */
public sealed interface SearchDestination {
    /** Opens the page of [series]. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : SearchDestination

    /** Opens the browse screen of a source, from the header of its results. */
    public data class OpenSource(
        val sourceId: String,
    ) : SearchDestination

    /** Opens the Sources page, from the empty state with no source installed. */
    public data object OpenSources : SearchDestination
}

/** Everything the Search tab shows. */
public data class SearchUiState(
    /** The text of the field, echoed. */
    val query: String = "",
    /**
     * How many times another page asked for a search: a title page, the tracker library, a link. The field did not type that [query],
     * so it takes it each time this goes up.
     */
    val asked: Int = 0,
    /** The text the results belong to: empty before any search, and until the first answer replaces it. */
    val searchedQuery: String = "",
    val phase: SearchPhase = SearchPhase.Idle,
    /** The sources to draw, in the order of the Sources page: those with results, and those with none while Hide Sources With No Results is off. */
    val sections: List<SearchSection> = emptyList(),
    /** Names of the sources still being asked, for "Searching A, B" and "Still searching: A, B". */
    val pendingSourceNames: List<String> = emptyList(),
    /** How many sources the search asked, so the bar shows how many have answered: this minus the pending ones. */
    val askedSources: Int = 0,
    val failures: List<SearchFailure> = emptyList(),
    val emptyReason: SearchEmptyReason? = null,
    /** The saved searches, newest first, shown while the field is empty. */
    val recent: List<String> = emptyList(),
    val librarySuggestions: List<LibrarySuggestion> = emptyList(),
    val options: SearchOptionsState = SearchOptionsState(),
    val message: UserMessage? = null,
    val navRequest: NavRequest<SearchDestination>? = null,
    /** The grid size and the In Library mark of the Library cards settings. */
    val marks: CoverMarks = CoverMarks(),
    /** The other names of the work the search also asked the sources for, for "Also searched as" under the field. Empty when none. */
    val alsoSearchedAs: List<String> = emptyList(),
)

/** What the reader can do on the Search tab. */
public sealed interface SearchEvent {
    /** The field changed. A search starts after the reader pauses typing, and the query is saved only if it finds something. */
    public data class QueryChanged(
        val text: String,
    ) : SearchEvent

    /** The reader pressed search, or chose a recent one: search now, and save the query whether or not it finds anything. */
    public data class Submit(
        val text: String,
    ) : SearchEvent

    /** Removes one saved search. */
    public data class RemoveRecent(
        val query: String,
    ) : SearchEvent

    /** Removes every saved search. */
    public data object ClearRecent : SearchEvent

    /** Asks every source again for the search on screen, bypassing the response cache (Command R on a Mac, pull to refresh). */
    public data object Refresh : SearchEvent

    /** Chooses which fields of a result the query must match. */
    public data class SetMatchScope(
        val scope: SearchMatchScope,
    ) : SearchEvent

    /** Chooses which kind of source is asked. */
    public data class SetContentKind(
        val kind: SearchContentKind,
    ) : SearchEvent

    /** Turns saving of recent searches on or off. */
    public data class SetSaveHistory(
        val enabled: Boolean,
    ) : SearchEvent

    /** Leaves sources with no match out of the results, or lists them with "No results". */
    public data class SetHideEmptySources(
        val enabled: Boolean,
    ) : SearchEvent

    /** Turns the search of the other names of a work on or off. */
    public data class SetAlternateNames(
        val enabled: Boolean,
    ) : SearchEvent

    /** Switches a source off for search, or back on. */
    public data class SetSourceExcluded(
        val sourceId: String,
        val excluded: Boolean,
    ) : SearchEvent

    /** Reveals a blurred cover for the screen. */
    public data class RevealCover(
        val sourceId: String,
        val mangaId: String,
    ) : SearchEvent

    /** Opens the page of a title in the results. */
    public data class OpenTitle(
        val sourceId: String,
        val mangaId: String,
    ) : SearchEvent

    /** Opens the page of a saved title that was suggested. */
    public data class OpenSuggestion(
        val series: SeriesRef,
    ) : SearchEvent

    /** Opens the browse screen of the source whose header was tapped. */
    public data class OpenSource(
        val sourceId: String,
    ) : SearchEvent

    /** The empty state's "Go to Sources". */
    public data object OpenSources : SearchEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : SearchEvent

    /** The view performed the request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SearchEvent
}
