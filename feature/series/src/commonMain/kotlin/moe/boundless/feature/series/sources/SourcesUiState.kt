package moe.boundless.feature.series.sources

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef

/** One source of a title in the Sources sheet: the saved title's own source or a copy another source holds of it. */
public data class SourcePill(
    val series: SeriesRef,
    val label: String,
    /** The source of the page that is open. It is shown highlighted and does nothing when tapped. */
    val isCurrent: Boolean,
    /** The saved title's own source, which cannot be unlinked. */
    val isOwner: Boolean,
    /** The source is installed and switched on, so its page can be opened. */
    val isAvailable: Boolean,
)

/** A source the reader can look for the same title in. */
public data class LinkCandidate(
    val sourceId: String,
    val name: String,
)

/** One title a source offered for the title being linked. */
public data class LinkResult(
    val series: SeriesRef,
    val title: String,
    val cover: ImageRef?,
)

/**
 * The Link Another Source sheet: pick one of the other installed sources, search it for the same title (the search starts with
 * this title's own name) and tap the result that is the same work. A plain search the reader confirms by eye, not a guess.
 */
public data class LinkSearch(
    val candidates: List<LinkCandidate>,
    val selected: String? = null,
    val query: String = "",
    val isSearching: Boolean = false,
    /** A search has finished, so an empty [results] means the source had nothing and not that nothing was asked. */
    val searched: Boolean = false,
    val results: List<LinkResult> = emptyList(),
    val error: String? = null,
) {
    /** Whether Search can be pressed. */
    public val canSearch: Boolean get() = selected != null && query.isNotBlank() && !isSearching
}

/** Where the sheet asks the navigation layer to go. */
public sealed interface SeriesSourcesDestination {
    /** Opens the page of another source's copy of the title, in place of the page that is open. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : SeriesSourcesDestination
}

/** Everything the Sources sheet shows. */
public data class SourcesUiState(
    val isLoaded: Boolean = false,
    /** The saved title the page belongs to, or null while it is neither saved nor linked to a saved one: then there are no sources to show. */
    val owner: SeriesRef? = null,
    /** The title's own source first, then the linked ones in the order they were linked. */
    val pills: List<SourcePill> = emptyList(),
    /** The link sheet, or null while it is closed. */
    val link: LinkSearch? = null,
    /** The pill an Unlink was asked for, waiting for the reader to confirm. */
    val unlinking: SourcePill? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<SeriesSourcesDestination>? = null,
) {
    /** Whether the page has anything to say about sources: a saved title, or a copy linked to one. */
    public val isAvailable: Boolean get() = owner != null

    /** How many sources the title has besides the one it was saved from. */
    public val linkedCount: Int get() = pills.count { !it.isOwner }
}

/** What the reader can do in the Sources sheet. */
public sealed interface SourcesEvent {
    /** Taps a source: opens its page, or says it is no longer installed. The open source does nothing. */
    public data class OpenSource(
        val series: SeriesRef,
    ) : SourcesEvent

    /** Long press on a linked source: asks to unlink it. */
    public data class AskUnlink(
        val series: SeriesRef,
    ) : SourcesEvent

    public data object ConfirmUnlink : SourcesEvent

    public data object CancelUnlink : SourcesEvent

    /** Opens the Link Another Source sheet, its search starting with [title] (the name of the title on the page). */
    public data class StartLink(
        val title: String = "",
    ) : SourcesEvent

    public data object CancelLink : SourcesEvent

    public data class SelectCandidate(
        val sourceId: String,
    ) : SourcesEvent

    public data class SetQuery(
        val text: String,
    ) : SourcesEvent

    public data object Search : SourcesEvent

    /** Binds a result of the search to the title. */
    public data class LinkResultTapped(
        val series: SeriesRef,
    ) : SourcesEvent

    public data class MessageShown(
        val id: Long,
    ) : SourcesEvent

    public data class NavHandled(
        val id: Long,
    ) : SourcesEvent
}
