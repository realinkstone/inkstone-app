package moe.boundless.feature.browse

import moe.boundless.core.common.NavRequest
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium

/** One installed, enabled source the reader can open from Browse. */
public data class BrowseSourceItem(
    val id: String,
    val name: String,
    val language: String?,
    val medium: SourceMedium,
    val rating: SourceContentRating,
    val icon: ImageRef?,
    val pinned: Boolean,
    /** Closed by the restricted content lock. The row still shows, with a lock, and opening it explains instead of loading. */
    val locked: Boolean,
)

/** Where Browse asks the navigation layer to go. */
public sealed interface BrowseHomeDestination {
    /** Opens the browse screen of the source with [sourceId]. */
    public data class OpenSource(
        val sourceId: String,
    ) : BrowseHomeDestination
}

/**
 * One pill of the bar along the top of Browse (the Flutter source pills): the Boundless page that says what the app is, or one
 * source whose catalog shows under the bar.
 */
public sealed interface BrowsePill {
    /** The Boundless page, where Browse opens. */
    public data object Info : BrowsePill

    /** The merged catalogue of every source (All Sources): the same work from several sources once. */
    public data object All : BrowsePill

    /** The catalog of the source with [sourceId]. */
    public data class Source(
        val sourceId: String,
    ) : BrowsePill
}

/** Everything the Browse tab shows: the pills along the top and the page of the selected one. */
public data class BrowseHomeUiState(
    val sources: List<BrowseSourceItem> = emptyList(),
    /** The pill whose page shows. It falls back to [BrowsePill.Info] when its source goes away. */
    val selected: BrowsePill = BrowsePill.Info,
    /** False until the installed list has been read once, so the empty state does not flash before it. */
    val isLoaded: Boolean = false,
    /** Whether the bar offers the All Sources pill: the setting is on and there is a source to read. */
    val allSourcesOffered: Boolean = false,
    val navRequest: NavRequest<BrowseHomeDestination>? = null,
)

/** What the reader can do on the Browse tab. */
public sealed interface BrowseHomeEvent {
    /** The reader tapped a pill: its page shows in place under the bar. */
    public data class SelectPill(
        val pill: BrowsePill,
    ) : BrowseHomeEvent

    /** The reader tapped a source. */
    public data class OpenSource(
        val sourceId: String,
    ) : BrowseHomeEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : BrowseHomeEvent
}
