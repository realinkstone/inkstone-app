package moe.boundless.desktop.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.desktop.ui.tabs.FakeCovers
import moe.boundless.feature.search.LibrarySuggestion
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchEvent
import moe.boundless.feature.search.SearchFailure
import moe.boundless.feature.search.SearchOptionsState
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchResultCard
import moe.boundless.feature.search.SearchSection
import moe.boundless.feature.search.SearchSourceOption
import moe.boundless.feature.search.SearchUiState
import moe.boundless.feature.search.SourceSearchStatus
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.search.SearchGrids
import moe.boundless.ui.app.search.SearchLibraryActions
import moe.boundless.ui.app.search.SearchScreen
import moe.boundless.ui.mint.MintTheme

/** A library that remembers what the menu of a cover asked of it. */
internal class FakeLibrary : SearchLibraryActions {
    val added = mutableListOf<Triple<String, SearchResultCard, SearchContentKind>>()
    val removed = mutableListOf<Pair<String, SearchResultCard>>()

    override fun add(
        sourceId: String,
        card: SearchResultCard,
        kind: SearchContentKind,
    ) {
        added += Triple(sourceId, card, kind)
    }

    override fun remove(
        sourceId: String,
        card: SearchResultCard,
    ) {
        removed += sourceId to card
    }
}

/**
 * The Search screen the way a platform hosts it, with fake covers. [copy] is the host's copy to the clipboard, null where there is none,
 * [menu] hears the entries the host would put in the menu of a title, and [library] is where Add to library and Remove go.
 */
@Composable
internal fun SearchUnderTest(
    state: SearchUiState,
    onEvent: (SearchEvent) -> Unit = {},
    library: SearchLibraryActions? = null,
    copy: ((String) -> Unit)? = null,
    menu: (List<CardMenuEntry>) -> Unit = {},
    autofocus: Boolean = false,
) {
    val grids = remember { SearchGrids() }
    MintTheme {
        FakeCovers {
            CompositionLocalProvider(
                LocalCopyText provides copy,
                LocalTitleMenu provides { entries, row ->
                    menu(entries())
                    row()
                },
            ) {
                SearchScreen(
                    state = state,
                    onEvent = onEvent,
                    animate = false,
                    pullToRefresh = false,
                    closeKeyboardOnScroll = false,
                    autofocus = autofocus,
                    grids = grids,
                    library = library,
                )
            }
        }
    }
}

internal object MintSearchFixtures {
    val alpha = SearchSourceOption("alpha", "Alpha Scans", enabledForSearch = true, skippedByType = false)
    val beta = SearchSourceOption("beta", "Beta Reader", enabledForSearch = true, skippedByType = false)
    val gamma = SearchSourceOption("gamma", "Gamma Hub", enabledForSearch = true, skippedByType = false)

    /** Two sources to ask and two searches saved. */
    val options = SearchOptionsState(sources = listOf(alpha, beta), savedSearchCount = 2)

    fun card(
        sourceId: String,
        id: String,
        title: String,
        blurred: Boolean = false,
        chapters: Int? = 12,
        rating: ContentRating? = null,
        status: MangaStatus = MangaStatus.Ongoing,
    ): SearchResultCard =
        SearchResultCard(
            mangaId = id,
            title = title,
            cover = ImageRef("https://img.example/$sourceId/$id.jpg", sourceId),
            coverBlurred = blurred,
            chapterCount = chapters,
            status = status,
            rating = rating,
        )

    fun section(
        sourceId: String,
        name: String,
        cards: List<SearchResultCard>,
    ): SearchSection = SearchSection(sourceId, name, iconUrl = null, status = SourceSearchStatus.Done, results = cards)

    /** Six titles, one of them rated. */
    val alphaSection: SearchSection =
        section(
            "alpha",
            "Alpha Scans",
            listOf(
                card("alpha", "a0", "The Tower Beyond", rating = ContentRating.Mature),
                card("alpha", "a1", "Quiet Harbor", status = MangaStatus.Completed),
                card("alpha", "a2", "Solo Ascent", chapters = 1, status = MangaStatus.Completed),
                card("alpha", "a3", "Dandadan"),
                card("alpha", "a4", "Iron Orchard", chapters = null),
                card("alpha", "a5", "Blue Meridian"),
            ),
        )

    /** Three titles, one of them hidden behind the content settings. */
    val betaSection: SearchSection =
        section(
            "beta",
            "Beta Reader",
            listOf(
                card("beta", "b0", "Tower of Glass"),
                card("beta", "b1", "Night Lantern", blurred = true),
                card("beta", "b2", "Orbit Seven"),
            ),
        )

    /** The tab as it opens, with two sources to ask. */
    fun idle(): SearchUiState = SearchUiState(options = options)

    fun recent(): SearchUiState = idle().copy(recent = listOf("solo leveling", "tower of god", "omniscient reader"))

    private fun searched(
        phase: SearchPhase,
        sections: List<SearchSection> = emptyList(),
        pending: List<String> = emptyList(),
        failures: List<SearchFailure> = emptyList(),
        reason: SearchEmptyReason? = null,
        asked: Int = 2,
    ): SearchUiState =
        SearchUiState(
            query = "tower",
            searchedQuery = "tower",
            phase = phase,
            sections = sections,
            pendingSourceNames = pending,
            askedSources = asked,
            failures = failures,
            emptyReason = reason,
            options = options,
        )

    fun results(): SearchUiState = searched(SearchPhase.Done, listOf(alphaSection, betaSection))

    fun searching(): SearchUiState = searched(SearchPhase.Searching, pending = listOf("Alpha Scans", "Beta Reader"))

    /** One source answered, the other is still out. */
    fun partial(): SearchUiState = searched(SearchPhase.Searching, listOf(alphaSection), pending = listOf("Beta Reader"))

    /** One source answered, one failed and a third is still out, with all three in the options. */
    fun mixed(): SearchUiState =
        searched(
            SearchPhase.Searching,
            listOf(alphaSection),
            pending = listOf("Gamma Hub"),
            failures = listOf(SearchFailure("beta", "Beta Reader", "Offline.")),
            asked = 3,
        ).let { it.copy(options = options.copy(sources = listOf(alpha, beta, gamma))) }

    fun oneFailed(): SearchUiState =
        searched(SearchPhase.Done, listOf(alphaSection), failures = listOf(SearchFailure("beta", "Beta Reader", "Offline.")))

    fun allFailed(): SearchUiState =
        searched(
            SearchPhase.Done,
            failures =
                listOf(
                    SearchFailure("alpha", "Alpha Scans", "Alpha is offline."),
                    SearchFailure("beta", "Beta Reader", "Beta is offline."),
                ),
            reason = SearchEmptyReason.AllSourcesFailed,
        )

    fun noResults(): SearchUiState = searched(SearchPhase.Done, reason = SearchEmptyReason.NoResults)

    fun noSources(): SearchUiState = SearchUiState(emptyReason = SearchEmptyReason.NoSourcesInstalled)

    fun nothingToSearch(): SearchUiState =
        SearchUiState(
            emptyReason = SearchEmptyReason.NoSourcesToSearch,
            options = options.copy(sources = options.sources.map { it.copy(enabledForSearch = false) }),
        )

    /** Thirty titles in the first source, so the second one's block is far below the first. */
    fun long(): SearchUiState {
        val many = section("alpha", "Alpha Scans", (0 until 30).map { card("alpha", "a$it", "Long title $it") })
        return searched(SearchPhase.Done, listOf(many, betaSection))
    }

    /** One title, as it is saved or not and shown or hidden, for the menu of a cover. */
    fun oneCard(
        blurred: Boolean = false,
        saved: Boolean = false,
    ): SearchUiState {
        val marks = CoverMarks(saved = if (saved) setOf(libraryKey(SeriesRef("alpha", "a0"))) else emptySet())
        val one = section("alpha", "Alpha Scans", listOf(card("alpha", "a0", "The Tower Beyond", blurred = blurred)))
        return searched(SearchPhase.Done, listOf(one), asked = 1).copy(marks = marks)
    }

    fun suggestion(): LibrarySuggestion = LibrarySuggestion(SeriesRef("alpha", "a0"), "The Tower Beyond", "Alpha Scans", null)
}
