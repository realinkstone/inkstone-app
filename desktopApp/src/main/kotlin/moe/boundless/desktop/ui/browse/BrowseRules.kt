package moe.boundless.desktop.ui.browse

import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowseHomeUiState
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TagFilterState
import moe.boundless.feature.browse.TagStatus
import moe.boundless.feature.browse.TitleCard

/** The content type of every cover of a grid or a rail, so the lazy layouts reuse their composition work. */
internal const val TITLE_CONTENT_TYPE = "title"

/** The content type of the one full width footer item of the grid. */
internal const val FOOTER_CONTENT_TYPE = "footer"

/** The key of the footer item. An Int cannot equal the string id of a title, so it never clashes with a cover. */
internal const val FOOTER_KEY: Int = -1

/** The two kinds the switch offers. `Both` is what a source is, not a choice the reader makes. */
internal val MediumChoices: List<SourceMedium> = listOf(SourceMedium.Comics, SourceMedium.Novel)

/** What the Browse tab shows beside its source list. */
internal sealed interface BrowseHomeBody {
    /** The installed list is read once first; until then the list would lose its entries a moment later. */
    data object Loading : BrowseHomeBody

    /** The Boundless page: where Browse opens, and what a fresh install with no source shows. */
    data object Info : BrowseHomeBody

    /** The catalog of the source with [sourceId], in place. */
    data class Source(
        val sourceId: String,
    ) : BrowseHomeBody
}

/** The body for [state]. A selected source that is not in the list shows the Boundless page. */
internal fun browseHomeBody(state: BrowseHomeUiState): BrowseHomeBody {
    val selected = state.selected
    return when {
        !state.isLoaded -> BrowseHomeBody.Loading
        selected is BrowsePill.Source && state.sources.any { it.id == selected.sourceId } -> BrowseHomeBody.Source(selected.sourceId)
        else -> BrowseHomeBody.Info
    }
}

/**
 * The pages of Browse in the order of the source list: the Boundless page first, then one page for each enabled source. The Android
 * Browse swipes between them, and here Ctrl+PageDown and Ctrl+PageUp (or Ctrl+Tab) step through them in the same order.
 */
internal object BrowsePages {
    /** The pill of every page. */
    fun of(sources: List<BrowseSourceItem>): List<BrowsePill> = listOf(BrowsePill.Info) + sources.map { BrowsePill.Source(it.id) }

    /** The place of [pill] among [pages]. A pill that has no page, such as a source that went away, is the Boundless page. */
    fun indexOf(
        pages: List<BrowsePill>,
        pill: BrowsePill,
    ): Int = pages.indexOf(pill).coerceAtLeast(0)

    /** The page [step] places from [current]. It stops at the first and the last page, as a swipe does, and never wraps round. */
    fun step(
        pages: List<BrowsePill>,
        current: BrowsePill,
        step: Int,
    ): BrowsePill = pages[(indexOf(pages, current) + step).coerceIn(0, pages.lastIndex)]
}

/** What sits under the feed chips of a source's browse page. */
internal sealed interface SourceBrowseBody {
    /** The installed list or the first page is on its way. */
    data object Loading : SourceBrowseBody

    /** The source cannot be browsed: a full page explanation and no request. */
    data class Unavailable(
        val availability: BrowseAvailability,
    ) : SourceBrowseBody

    /** The first page failed and nothing is shown: the error with Retry. */
    data class Failed(
        val error: ScreenError,
    ) : SourceBrowseBody

    /** Nothing to show, and why. */
    data class Empty(
        val reason: EmptyReason,
    ) : SourceBrowseBody

    /** The cover grid with the footer under it. */
    data class Grid(
        val footer: GridFooter,
    ) : SourceBrowseBody
}

/** What the last full width item of the grid says. The end of a feed has no footer. */
internal sealed interface GridFooter {
    data object None : GridFooter

    /** A page is in flight. */
    data object Loading : GridFooter

    /** The last page failed: its message with Retry, under the titles that were kept. */
    data class Failed(
        val error: ScreenError,
    ) : GridFooter
}

/** What a source's browse page shows for this state. */
internal fun sourceBrowseBody(state: SourceBrowseUiState): SourceBrowseBody {
    val error = state.error
    val reason = state.emptyReason
    return when {
        state.availability == BrowseAvailability.Loading -> SourceBrowseBody.Loading

        state.availability != BrowseAvailability.Ready -> SourceBrowseBody.Unavailable(state.availability)

        state.items.isNotEmpty() -> SourceBrowseBody.Grid(gridFooter(state, error))

        error != null -> SourceBrowseBody.Failed(error)

        reason != null && !state.paging.isLoading -> SourceBrowseBody.Empty(reason)

        // The first page is in flight, or about to be: the pager asks as soon as the source is ready.
        else -> SourceBrowseBody.Loading
    }
}

private fun gridFooter(
    state: SourceBrowseUiState,
    error: ScreenError?,
): GridFooter =
    when {
        error != null -> GridFooter.Failed(error)
        state.paging.isLoading -> GridFooter.Loading
        else -> GridFooter.None
    }

/** The chapter count a cover writes under its title, or null when the source gave none or zero: "0 chapters" says nothing. */
internal fun TitleCard.shownChapterCount(): Int? = chapterCount?.takeIf { it > 0 }

/** What a click on a cover does: a blurred one is shown first, a shown one is opened. */
internal fun TitleCard.tapEvent(): SourceBrowseEvent =
    if (coverBlurred) SourceBrowseEvent.RevealCover(mangaId) else SourceBrowseEvent.OpenTitle(mangaId)

/**
 * The event for text the reader typed in the search field, or null when it would change nothing. The holder trims the text it is
 * given, so the comparison is on the trimmed text too, and a field with only spaces in it clears the search.
 */
internal fun searchEventFor(
    typed: String,
    current: String,
): SourceBrowseEvent.Search? {
    val text = typed.trim()
    return if (text == current) null else SourceBrowseEvent.Search(text)
}

/** What the genre panel shows for the state of the filter. */
internal sealed interface TagPanelBody {
    /** The tags are on their way. The panel asks as it opens, so "not loaded" is only the moment before. */
    data object Loading : TagPanelBody

    /** The source's tags as chips. [firstOnlyNote] is set while more than one is chosen: some sources read only the first. */
    data class Chips(
        val firstOnlyNote: Boolean,
    ) : TagPanelBody

    /** The source declares no filter. */
    data object NoFilters : TagPanelBody

    /** Asking failed. Retry asks again. */
    data object Failed : TagPanelBody
}

/** The panel body for [tags]. */
internal fun tagPanelBody(tags: TagFilterState): TagPanelBody =
    when (tags.status) {
        TagStatus.NotLoaded, TagStatus.Loading -> TagPanelBody.Loading
        TagStatus.Ready -> TagPanelBody.Chips(firstOnlyNote = tags.selectedIds.size > 1)
        TagStatus.Unavailable -> TagPanelBody.NoFilters
        TagStatus.Failed -> TagPanelBody.Failed
    }

/** The record a cover saves to the library: what the card knows, with no chapter total so the first real count is a quiet baseline. */
internal fun TitleCard.toNewEntry(
    source: BrowseSourceItem,
    medium: SourceMedium,
): NewLibraryEntry {
    val rawStatus = status.rawText()
    return NewLibraryEntry(
        series = SeriesRef(source.id, mangaId),
        sourceLabel = source.name,
        title = title,
        subtitle = rawStatus,
        coverUrl = cover?.url?.takeIf { it.isNotBlank() },
        imageHeaders = cover?.headers,
        contentRating = rating,
        status = rawStatus,
        medium = if (source.medium == SourceMedium.Both) medium else source.medium,
        knownChapterCount = null,
    )
}

// The words the status parser reads back, so a saved card shows the same badge the cover had.
internal fun MangaStatus.rawText(): String? =
    when (this) {
        MangaStatus.Ongoing -> "ongoing"
        MangaStatus.Completed -> "completed"
        MangaStatus.Hiatus -> "hiatus"
        MangaStatus.Cancelled -> "cancelled"
        MangaStatus.Unknown -> null
    }
