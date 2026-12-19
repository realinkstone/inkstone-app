package moe.boundless.feature.library

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySort
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.TitleDetails

/** How far the Library tab has got. [Ready] holds even when the library is empty: that is [LibraryEmptyReason]. */
public enum class LibraryPhase {
    Loading,
    Ready,

    /** The first page failed and none is kept. */
    Failed,
}

/** Which kind of tab a chip of the rail is. The view writes the names of All and Uncategorized in its own language. */
public enum class LibraryTabKind {
    All,
    Uncategorized,
    Shelf,
}

/**
 * One chip of the category rail. [id] is `all`, `uncategorized` or the uuid of a shelf, and it is what `SelectTab` sends.
 * [name] is the shelf's own name and is null for the two built in tabs.
 */
public data class LibraryTab(
    val id: String,
    val kind: LibraryTabKind,
    val name: String?,
    val titleCount: Int,
)

/** One saved title as a cover card or a list row draws it. [key] is the stable key of the lazy list. */
public data class LibraryCard(
    val key: String,
    val series: SeriesRef,
    val title: String,
    val sourceLabel: String,
    val cover: ImageRef?,
    /** The cover is hidden behind a blur until the reader taps it (the content rule says Blur). */
    val coverBlurred: Boolean,
    val status: MangaStatus,
    val rating: ContentRating?,
    /** Chapters that arrived since the reader last looked at the list: the "+N New" badge. */
    val newChapters: Int,
    /** Known chapters minus finished ones: the unread badge. Zero while the total is unknown. */
    val unreadChapters: Int,
    /** The chapter total, or null while no source has reported one. */
    val knownChapters: Int?,
    /** Finished chapters, for the progress readout "N of M". */
    val readChapters: Int,
    /** How far along the reader is, 0 to 1000, or null while the total is unknown. */
    val progressPermille: Int?,
    val pinned: Boolean,
    val medium: SourceMedium?,
    /** Chapters of the title that are downloaded now: the downloaded badge. Laid over the cards by the state holder. */
    val downloadedChapters: Int = 0,
    /** The score from the reader's tracker, or null when the title has none: the tracker score badge and the extra info line. */
    val trackerScore: Double? = null,
)

/** The Edit Details sheet while it is open: the title it edits and what it starts from. */
public data class LibraryDetails(
    val series: SeriesRef,
    val details: TitleDetails,
)

/** One title of the Continue Reading rail. */
public data class ContinueCard(
    val key: String,
    val series: SeriesRef,
    val title: String,
    val cover: ImageRef?,
    val coverBlurred: Boolean,
    val progressPermille: Int?,
    /** Chapters that arrived since the reader last looked: the "+N New" mark of the Covers and Compact styles. */
    val newChapters: Int = 0,
)

/** The look of the grid or list, from the preferences. */
public data class LibraryLook(
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.Grid,
    val density: LibraryGridDensity = LibraryGridDensity.Medium,
    val badges: LibraryBadges = LibraryBadges(),
    val progressReadout: LibraryProgressReadout = LibraryProgressReadout.None,
    val progressStyle: CardProgressStyle = CardProgressStyle.BottomBar,
    /** A line under each grid title with its status, chapter count and tracker score. */
    val showExtraCardInfo: Boolean = false,
    val continueRailStyle: ContinueRailStyle = ContinueRailStyle.Cards,
    val showFilterChips: Boolean = true,
    val showContinueRail: Boolean = true,
)

/** What narrows the list besides the tab. [filters] is the Filters sheet; the chip and the search are the quick ones. */
public data class LibraryNarrowing(
    val progress: LibraryProgressFilter = LibraryProgressFilter.All,
    val sourceIds: Set<String> = emptySet(),
    val statuses: Set<MangaStatus> = emptySet(),
    val contentType: LibraryContentType = LibraryContentType.All,
    /** Only titles with a starred chapter. */
    val bookmarkedOnly: Boolean = false,
    /** The text the search field was given, echoed so a restored screen shows it. The view keeps what is typed. */
    val search: String = "",
) {
    /** True when the Filters sheet narrows the list. */
    val facetsActive: Boolean get() =
        sourceIds.isNotEmpty() || statuses.isNotEmpty() || contentType != LibraryContentType.All || bookmarkedOnly

    /** True when anything but the tab narrows the list: the empty state then offers "Clear Filters". */
    val isNarrowing: Boolean get() = facetsActive || progress != LibraryProgressFilter.All || search.isNotBlank()
}

/** A source with saved titles, for the source filter pills. */
public data class LibrarySourcePill(
    val sourceId: String,
    val label: String,
    val titleCount: Int,
)

/** The titles the reader picked. Empty and inactive means the grid is not in selection mode. */
public data class LibrarySelection(
    val active: Boolean = false,
    /** The [LibraryCard.key] of each picked title. */
    val keys: Set<String> = emptySet(),
) {
    /** How many titles are picked. */
    val count: Int get() = keys.size
}

/** Paging of the card list. The list is paged by the database: [hasMore] says another page exists. */
public data class LibraryPaging(
    val hasMore: Boolean = false,
    val isLoadingMore: Boolean = false,
    /** A page after the first failed. The cards loaded so far stay; `LoadMore` asks again. */
    val error: ScreenError? = null,
)

/** Why the list is empty, when it is. */
public enum class LibraryEmptyReason {
    /** Nothing is saved. The empty state offers Browse. */
    NoTitles,

    /** The tab is a shelf or Uncategorized with nothing on it. */
    TabEmpty,

    /** Something narrows the list and no title passes. The empty state offers Clear Filters. */
    NoMatches,

    /** Titles are saved and the content rules hide every one of them. */
    AllHidden,
}

/** The bulk actions of the selection bar that can take long enough to show progress. */
public enum class LibraryBulkAction {
    Remove,
    MarkRead,
    MarkUnread,
    Pin,
}

/**
 * A bulk action in progress. Mark Read fetches a chapter list per title, so [done] climbs title by title; the others are one
 * transaction and jump from 0 to [total]. The selection bar is disabled while it shows, selection mode is left when the
 * action succeeds, and a failure keeps the selection.
 */
public data class LibraryBulkProgress(
    val action: LibraryBulkAction,
    val done: Int,
    val total: Int,
)

/** Where the Library asks the navigation layer to go. */
public sealed interface LibraryDestination {
    /** Opens the series page of a title. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : LibraryDestination

    /** Opens the reader at a chapter. The reader slice handles it; until then the apps do nothing with it. */
    public data class OpenChapter(
        val chapter: ChapterRef,
    ) : LibraryDestination

    /** Opens the assignment sheet for these titles ("Move to category"). */
    public data class AssignCategories(
        val series: List<SeriesRef>,
    ) : LibraryDestination

    /**
     * Opens the "Migrate to" sheet for these titles. [matchTarget] narrows the move to the titles whose own source goes by the picked
     * target's name, when any do: the Library health banner offers every title on a missing source at once.
     */
    public data class Migrate(
        val series: List<SeriesRef>,
        val matchTarget: Boolean = false,
    ) : LibraryDestination

    /** Opens the Manage Categories screen. */
    public data object ManageCategories : LibraryDestination

    /** Opens the Library Updates settings page. */
    public data object OpenUpdateSettings : LibraryDestination

    /** Opens the Missing Sources page. */
    public data object FindMissingSources : LibraryDestination

    /** Opens Merge Duplicates. */
    public data object MergeDuplicates : LibraryDestination
}

/** A source that has saved titles in the Library and is no longer installed. */
public data class MissingSource(
    val sourceId: String,
    val label: String,
    val titleCount: Int,
)

/**
 * The nudge for titles whose source is not installed: how many there are, from which sources, and [key], which names the set so
 * a dismissal holds until the set changes.
 */
public data class LibraryHealth(
    val titleCount: Int,
    val sources: List<MissingSource>,
    val key: String,
)

/** Everything the Library tab shows. */
public data class LibraryUiState(
    val phase: LibraryPhase = LibraryPhase.Loading,
    /** All, Uncategorized when some title is on no shelf and a shelf exists, then the shelves shown in the rail. */
    val tabs: List<LibraryTab> = emptyList(),
    val selectedTabId: String = ALL_TAB_ID,
    /** The sort in force for this tab: the shelf's own or the Library's. */
    val sort: LibrarySort = LibrarySort(),
    val look: LibraryLook = LibraryLook(),
    val narrowing: LibraryNarrowing = LibraryNarrowing(),
    val sourcePills: List<LibrarySourcePill> = emptyList(),
    /**
     * The prefix of the list loaded so far, pinned titles first. The header says "N titles" with N the selected tab's
     * [LibraryTab.titleCount] while nothing narrows the list, and "M of N" when something does, M being `cards.size` with a
     * "+" after it while [LibraryPaging.hasMore]: the exact count of a narrowed list is known only at its last page.
     */
    val cards: List<LibraryCard> = emptyList(),
    val paging: LibraryPaging = LibraryPaging(),
    /** Titles saved in all (the All tab's count). Zero is what tells [LibraryEmptyReason.NoTitles] from the other empty states. */
    val totalTitles: Int = 0,
    val continueReading: List<ContinueCard> = emptyList(),
    /** The first titles of each chip but the one in front, read when a sideways swipe begins. */
    val previews: Map<LibraryProgressFilter, List<LibraryCard>> = emptyMap(),
    val selection: LibrarySelection = LibrarySelection(),
    val update: LibraryUpdateProgress = LibraryUpdateProgress.Idle,
    /** The bulk action that is running, for a progress bar under the top bar. Null when none runs. */
    val bulk: LibraryBulkProgress? = null,
    val emptyReason: LibraryEmptyReason? = null,
    /** The first page failed and none is kept: the full screen with Retry. */
    val error: ScreenError? = null,
    /** "Which chapter?" after a Continue that could not be pinned to one chapter. */
    val chapterChoices: ChapterChoices? = null,
    /** The Edit Details sheet of the one selected title, or null while it is closed. */
    val details: LibraryDetails? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<LibraryDestination>? = null,
    /** Titles saved from sources that are not installed, and not dismissed. Null when there are none or the reader dismissed them. */
    val health: LibraryHealth? = null,
    /**
     * Pull to refresh is holding its spinner. It lets go when the check ends or after 2.5 seconds, whichever comes first, while the
     * check carries on and [update] shows how far it is. The view's refresh indicator reads this and sends nothing back.
     */
    val isRefreshing: Boolean = false,
) {
    /** The ids of the two tabs that are not shelves. */
    public companion object {
        /** The id of the All tab. */
        public const val ALL_TAB_ID: String = "all"

        /** The id of the Uncategorized tab. */
        public const val UNCATEGORIZED_TAB_ID: String = "uncategorized"
    }
}
