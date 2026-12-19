package moe.boundless.ui.app.history

import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState

/** What the History page body shows. */
internal enum class HistoryBody { Loading, Failed, Empty, NoMatches, List }

/** The one facet of the strip over the list. The strip picks one at a time, so the page never holds a mix a person cannot see. */
internal enum class HistoryFacet { All, InLibrary, NotSaved, Downloaded, Comics, Novels }

internal object HistoryRules {
    fun bodyOf(state: HistoryUiState): HistoryBody =
        when {
            state.phase == HistoryPhase.Loading && state.sections.isEmpty() -> HistoryBody.Loading
            state.phase == HistoryPhase.Failed && state.sections.isEmpty() -> HistoryBody.Failed
            state.sections.all { it.rows.isEmpty() } -> if (isNarrowed(state)) HistoryBody.NoMatches else HistoryBody.Empty
            else -> HistoryBody.List
        }

    fun isNarrowed(state: HistoryUiState): Boolean = state.filters.isNarrowing || state.search.isNotBlank()

    /** The facet [filters] amount to; a mix the strip cannot show reads as the strongest part of it. */
    fun facetOf(filters: HistoryFilters): HistoryFacet =
        when {
            filters.downloadedOnly -> HistoryFacet.Downloaded
            filters.libraryScope == HistoryLibraryScope.InLibrary -> HistoryFacet.InLibrary
            filters.libraryScope == HistoryLibraryScope.NotInLibrary -> HistoryFacet.NotSaved
            filters.contentType == LibraryContentType.Comics -> HistoryFacet.Comics
            filters.contentType == LibraryContentType.Novels -> HistoryFacet.Novels
            else -> HistoryFacet.All
        }

    /** The events that turn [filters] into exactly [facet], leaving the sources alone. */
    fun eventsFor(
        facet: HistoryFacet,
        filters: HistoryFilters,
    ): List<HistoryEvent> {
        val scope =
            when (facet) {
                HistoryFacet.InLibrary -> HistoryLibraryScope.InLibrary
                HistoryFacet.NotSaved -> HistoryLibraryScope.NotInLibrary
                else -> HistoryLibraryScope.Any
            }
        val type =
            when (facet) {
                HistoryFacet.Comics -> LibraryContentType.Comics
                HistoryFacet.Novels -> LibraryContentType.Novels
                else -> LibraryContentType.All
            }
        val downloaded = facet == HistoryFacet.Downloaded
        return buildList {
            if (filters.libraryScope != scope) add(HistoryEvent.SetLibraryScope(scope))
            if (filters.contentType != type) add(HistoryEvent.SetContentType(type))
            if (filters.downloadedOnly != downloaded) add(HistoryEvent.SetDownloadedOnly(downloaded))
        }
    }

    /** The events that leave [sourceId] the only source shown, or every source when it is null. */
    fun sourceEvents(
        sourceId: String?,
        chosen: Set<String>,
    ): List<HistoryEvent> =
        buildList {
            chosen.filter { it != sourceId }.forEach { add(HistoryEvent.ToggleSource(it)) }
            if (sourceId != null && sourceId !in chosen) add(HistoryEvent.ToggleSource(sourceId))
        }

    /** The count a facet carries in the strip, or null for All. */
    fun countOf(
        facet: HistoryFacet,
        state: HistoryUiState,
    ): Int? =
        when (facet) {
            HistoryFacet.All -> null
            HistoryFacet.InLibrary -> state.facetCounts.inLibrary
            HistoryFacet.NotSaved -> state.facetCounts.notInLibrary
            HistoryFacet.Downloaded -> state.facetCounts.downloaded
            HistoryFacet.Comics -> state.facetCounts.comics
            HistoryFacet.Novels -> state.facetCounts.novels
        }

    /** The facets worth offering: All always, the others only when they would show something. */
    fun facetsShown(state: HistoryUiState): List<HistoryFacet> {
        val current = facetOf(state.filters)
        return HistoryFacet.entries.filter { it == HistoryFacet.All || it == current || (countOf(it, state) ?: 0) > 0 }
    }

    /** Percent read, 0 to 100. */
    fun percent(permille: Int): Int = (permille.coerceIn(0, 1000) + 5) / 10

    /** The row the page opens with as its poster: the one read last, when the list is in that order. */
    fun featureOf(state: HistoryUiState): HistoryRow? =
        state.sections
            .firstOrNull()
            ?.rows
            ?.firstOrNull()
}
