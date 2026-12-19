package moe.boundless.desktop.ui.search

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.search.LibrarySuggestion
import moe.boundless.feature.search.SearchEmptyReason
import moe.boundless.feature.search.SearchFailure
import moe.boundless.feature.search.SearchOptionsState
import moe.boundless.feature.search.SearchPhase
import moe.boundless.feature.search.SearchResultCard
import moe.boundless.feature.search.SearchSection
import moe.boundless.feature.search.SearchSourceOption
import moe.boundless.feature.search.SearchUiState
import moe.boundless.feature.search.SourceSearchStatus

/** A result with the fields a test cares about. */
internal fun resultCard(
    mangaId: String = "m1",
    title: String = "Title",
    blurred: Boolean = false,
    chapters: Int? = 12,
    rating: ContentRating? = null,
    status: MangaStatus = MangaStatus.Ongoing,
): SearchResultCard =
    SearchResultCard(
        mangaId = mangaId,
        title = title,
        cover = null,
        coverBlurred = blurred,
        chapterCount = chapters,
        status = status,
        rating = rating,
    )

/** A source's block with cards of the given ids, titled "Title <id>". */
internal fun section(
    sourceId: String,
    vararg mangaIds: String,
    name: String = "Source $sourceId",
    iconUrl: String? = null,
): SearchSection =
    SearchSection(
        sourceId = sourceId,
        sourceName = name,
        iconUrl = iconUrl,
        status = SourceSearchStatus.Done,
        results = mangaIds.map { resultCard(mangaId = it, title = "Title $it") },
    )

/** A saved title that matches the text. */
internal fun suggestion(
    sourceId: String = "a",
    mangaId: String = "s1",
    title: String = "Saved",
): LibrarySuggestion = LibrarySuggestion(SeriesRef(sourceId, mangaId), title, "Alpha", null)

/** One installed source in the options. */
internal fun sourceOption(
    id: String = "a",
    name: String = "Alpha",
    enabled: Boolean = true,
    skippedByType: Boolean = false,
): SearchSourceOption = SearchSourceOption(sourceId = id, name = name, enabledForSearch = enabled, skippedByType = skippedByType)

/** A state with the fields a test cares about; the rest is the idle tab. [searched] is both the field's echo and the query on screen. */
internal fun searchState(
    phase: SearchPhase = SearchPhase.Idle,
    sections: List<SearchSection> = emptyList(),
    pending: List<String> = emptyList(),
    failures: List<SearchFailure> = emptyList(),
    reason: SearchEmptyReason? = null,
    recent: List<String> = emptyList(),
    suggestions: List<LibrarySuggestion> = emptyList(),
    options: SearchOptionsState = SearchOptionsState(),
    searched: String = "",
): SearchUiState =
    SearchUiState(
        query = searched,
        searchedQuery = searched,
        phase = phase,
        sections = sections,
        pendingSourceNames = pending,
        failures = failures,
        emptyReason = reason,
        recent = recent,
        librarySuggestions = suggestions,
        options = options,
    )

/** Two sources in the options, as the Sources page lists them. */
internal val TWO_SOURCES: SearchOptionsState =
    SearchOptionsState(
        sources = listOf(sourceOption("a", "Alpha Scans"), sourceOption("b", "Beta Reader")),
        savedSearchCount = 2,
    )
