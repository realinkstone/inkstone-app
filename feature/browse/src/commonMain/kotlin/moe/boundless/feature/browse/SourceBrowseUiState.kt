package moe.boundless.feature.browse

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SortOption
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.library.CoverMarks

/** Whether the source can be browsed at all. Anything but [Ready] is a full screen explanation and no request is sent. */
public enum class BrowseAvailability {
    /** The installed list has not been read yet. */
    Loading,
    Ready,

    /** Uninstalled while the screen was open, or opened with an id that is not installed. */
    NotInstalled,

    /** The reader switched it off in its settings. */
    Disabled,

    /** Closed by the restricted content lock. */
    Locked,
}

/** One feed the source declares, as a chip. Pinned feeds come first, most recently pinned first. */
public data class FeedChip(
    val id: String,
    val name: String,
    val pinned: Boolean,
)

/**
 * One cover in the grid. It carries what a card draws and nothing else: text the view formats itself ("12 chapters") is a
 * number, a status is an enum, a badge is a rating. [mangaId] is the stable key of the lazy grid.
 */
public data class TitleCard(
    val mangaId: String,
    val title: String,
    val cover: ImageRef?,
    /** The content rules say blur and the reader has not tapped to reveal it. */
    val coverBlurred: Boolean,
    val chapterCount: Int?,
    val status: MangaStatus,
    /** The title's own rating, for the M or R badge. Null when the source declared none. */
    val rating: ContentRating?,
    /**
     * What the lead card of a feed adds to the cover: the source's own score in its own scale, up to three genres and the start of the
     * synopsis. Only the feeds drawn as a Spotlight carry them, and never for a cover the content rules blur: a card that hides its
     * cover does not tell the story either. Null and empty when the source gave none or the card is not a lead card.
     */
    val score: Double? = null,
    val genres: List<String> = emptyList(),
    val blurb: String? = null,
    /** The wide art and the title's logo a lead card draws in place of the cover and the name. Null for a blurred cover. */
    val backdrop: ImageRef? = null,
    val logo: ImageRef? = null,
)

/** Where a source's tag filter stands. Tags are fetched when the reader first opens the filter, not at load. */
public enum class TagStatus {
    NotLoaded,
    Loading,
    Ready,

    /** The source declares no filter. Remembered for the screen, and the filter button goes away. */
    Unavailable,

    /** Asking failed. Not remembered: the sheet offers Retry, which sends `LoadTags` again. The filter button stays. */
    Failed,
}

/** The genre filter of a source: what it offers, and what the reader chose. */
public data class TagFilterState(
    val status: TagStatus = TagStatus.NotLoaded,
    val available: List<SearchTag> = emptyList(),
    /** The chosen tag ids. A source may honor only the first. */
    val selectedIds: List<String> = emptyList(),
    /** The tag ids left out. A source that does not read them ignores them, and the grid hides the titles that list one. */
    val excludedIds: List<String> = emptyList(),
) {
    /** Whether any tag is chosen or left out. */
    val isActive: Boolean get() = selectedIds.isNotEmpty() || excludedIds.isNotEmpty()

    /**
     * Whether the view shows the filter button. The tags load only when the reader first opens the filter, so the button
     * cannot wait for them to exist: it shows until the source is known to declare none.
     */
    val showsFilterButton: Boolean get() = status != TagStatus.Unavailable
}

/** What the paging of the grid is doing. The numbers are for the footer and the empty states. */
public data class PagingState(
    /** A page is in flight. */
    val isLoading: Boolean = false,
    /** The first page of a feed, a search or a refresh is in flight and the grid is still empty or about to be replaced. */
    val isReplacing: Boolean = false,
    /** The source has no further page. */
    val endReached: Boolean = false,
    /**
     * Pages kept arriving and none added a title the reader may see, so loading stopped on its own. The view offers
     * "Load more" (`ContinueLoading`) instead of paging a catalog to its end behind a hidden grid.
     */
    val autoFillStopped: Boolean = false,
    val pagesLoaded: Int = 0,
)

/** Why the grid is empty when nothing is loading and nothing failed. */
public enum class EmptyReason {
    /** The source answered with nothing for this feed, search or filter. */
    NoResults,

    /** Titles loaded but the content rules hide every one of them. */
    AllHidden,
}

/** What one section of the List layout shows. */
public sealed interface SectionPhase {
    /** The first page of the feed is on its way. */
    public data object Loading : SectionPhase

    /** The feed came back with titles the rules show. [letters] bands an alphabetical Sheet, or is null for any other module. */
    public data class Ready(
        val items: List<TitleCard>,
        val letters: List<LetterGroup>? = null,
    ) : SectionPhase

    /** The feed came back with nothing, or only titles the rules hide. */
    public data object Empty : SectionPhase

    /** Asking the feed failed. The row offers Retry. */
    public data class Failed(
        val error: ScreenError,
    ) : SectionPhase
}

/** The module a feed of the modern List layout is drawn as (the Flutter v4 rails). */
public enum class RailModule {
    /** The lead: the first feed, a swiping spotlight of big cards. */
    Spotlight,

    /** A ruled, paged index: small covers, titles and a chapter column. */
    Ledger,

    /** Covers on a floor, the first one popped to the lead size. */
    Plates,

    /** A two row proof sheet: cover and title only. */
    Sheet,
}

/** The titles of an alphabetical Sheet that file under one [letter], by their index in the section's items. */
public data class LetterGroup(
    val letter: String,
    val indices: List<Int>,
)

/** One feed of the List layout: a titled block of covers with its own state, drawn as [module]. */
public data class FeedSection(
    val feed: FeedChip,
    val phase: SectionPhase,
    val module: RailModule = RailModule.Ledger,
)

/** Where a source's browse screen asks the navigation layer to go. */
public sealed interface SourceBrowseDestination {
    /** Opens the series page of [series]. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : SourceBrowseDestination
}

/** Everything one source's browse screen shows. */
public data class SourceBrowseUiState(
    val availability: BrowseAvailability = BrowseAvailability.Loading,
    val source: BrowseSourceItem? = null,
    val feeds: List<FeedChip> = emptyList(),
    val selectedFeedId: String? = null,
    /** How the catalog is laid out, from the Appearance setting. */
    val layout: BrowseLayout = BrowseLayout.Default,
    /** The List layout's rows: one per declared feed, empty until the feeds are known and in the Top Bar layout. */
    val sections: List<FeedSection> = emptyList(),
    /** The reader opened one feed of the List layout in full: its grid shows with a way back to the rows. */
    val seeAll: Boolean = false,
    /** True for a source that mixes comics and novels, which gets the two way switch. */
    val showMediumToggle: Boolean = false,
    val medium: SourceMedium = SourceMedium.Comics,
    /**
     * The search in force, empty for none. While it is set, or a tag is chosen, the feed row is hidden and the request
     * carries the default feed (see [showsFeedRow]).
     */
    val query: String = "",
    val tags: TagFilterState = TagFilterState(),
    val items: List<TitleCard> = emptyList(),
    val paging: PagingState = PagingState(),
    val emptyReason: EmptyReason? = null,
    /** Set when the last page failed. With [items] it is a footer with Retry, without them a full screen. */
    val error: ScreenError? = null,
    val navRequest: NavRequest<SourceBrowseDestination>? = null,
    /** The grid size and the In Library mark of the Library cards settings. */
    val marks: CoverMarks = CoverMarks(),
    /** The orders the source offers, read with its tags. Empty when it offers none. */
    val sortOptions: List<SortOption> = emptyList(),
    /** The chosen order, or null for the source's own. */
    val sortId: String? = null,
    /** The person whose titles are listed, opened from a title page's cast, or null. */
    val personName: String? = null,
) {
    /** True while a sort or a person narrows the catalog, which, like a search, shows the grid and hides the feeds. */
    private val ordered: Boolean get() = sortId != null || personName != null

    /**
     * Whether the view shows the row of feed chips: the source declares feeds and neither a search nor a tag filter is in
     * force. Both send the default feed, because a source documents `feed` as browse only and may ignore a tag on any other.
     * One rule, so both platforms hide the row at the same moment.
     */
    val showsFeedRow: Boolean get() = layout == BrowseLayout.TopBar && feeds.isNotEmpty() && query.isEmpty() && !tags.isActive && !ordered

    /**
     * Whether the view shows the List layout's rows instead of the grid: the layout is List, the source declares feeds, nothing narrows
     * the catalog (a search or a tag falls back to the grid of the default feed) and no feed was opened in full.
     */
    val showsSections: Boolean
        get() = layout == BrowseLayout.Sectioned && feeds.isNotEmpty() && query.isEmpty() && !tags.isActive && !seeAll && !ordered
}

/** What the reader can do on a source's browse screen. */
public sealed interface SourceBrowseEvent {
    /** See all on a row of the List layout: that feed opens in full, as a grid. */
    public data class OpenSeeAll(
        val feedId: String,
    ) : SourceBrowseEvent

    /** Back from a feed opened in full to the rows. */
    public data object CloseSeeAll : SourceBrowseEvent

    /** Asks a row that failed again. */
    public data class RetrySection(
        val feedId: String,
    ) : SourceBrowseEvent

    /** Shows another of the source's feeds. */
    public data class SelectFeed(
        val feedId: String,
    ) : SourceBrowseEvent

    /** Pins the feed first in the row, or unpins it. */
    public data class TogglePinFeed(
        val feedId: String,
    ) : SourceBrowseEvent

    /** Chooses comics or novels on a source that has both. A `Both` value is ignored: it is what a source is, not a choice. */
    public data class SelectMedium(
        val medium: SourceMedium,
    ) : SourceBrowseEvent

    /** Runs a search. Empty text clears it. The view keeps the text being typed; this is the submitted one. */
    public data class Search(
        val text: String,
    ) : SourceBrowseEvent

    /** Opens the tag filter: fetches the tags the first time. */
    public data object LoadTags : SourceBrowseEvent

    /** Lists the catalog in one of the source's orders, or in its own with null. */
    public data class SelectSort(
        val sortId: String?,
    ) : SourceBrowseEvent

    /** Lists one person's titles, from a title page's cast: [feed] is the id the source gave for them. */
    public data class OpenPersonFeed(
        val feed: String,
        val name: String,
    ) : SourceBrowseEvent

    /** Back from a person's titles to the catalog. */
    public data object ClosePersonFeed : SourceBrowseEvent

    /** Steps the tag round: off, chosen, left out, off. */
    public data class CycleTag(
        val tagId: String,
    ) : SourceBrowseEvent

    /** Leaves the tag out, or takes it back in when it is already left out. */
    public data class ExcludeTag(
        val tagId: String,
    ) : SourceBrowseEvent

    /** Chooses the tag, or unchooses it when it is already chosen. */
    public data class ToggleTag(
        val tagId: String,
    ) : SourceBrowseEvent

    /** Unchooses every tag. */
    public data object ClearTags : SourceBrowseEvent

    /** The reader scrolled near the end, or the grid does not fill the window. Ignored while a page is in flight or just failed. */
    public data object LoadMore : SourceBrowseEvent

    /** The explicit "Load more" after loading stopped on its own, or Retry after a failure. Always allowed. */
    public data object ContinueLoading : SourceBrowseEvent

    /** Pull to refresh: starts again from the first page and skips the short response cache. */
    public data object Refresh : SourceBrowseEvent

    /** Taps a blurred cover to show it. Lasts until the screen is closed. */
    public data class RevealCover(
        val mangaId: String,
    ) : SourceBrowseEvent

    /** The reader tapped a cover that is shown. */
    public data class OpenTitle(
        val mangaId: String,
    ) : SourceBrowseEvent

    /** The view performed the navigation request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : SourceBrowseEvent
}
