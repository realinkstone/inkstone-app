package moe.boundless.feature.history

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentType

/** How far the History tab has got. */
public enum class HistoryPhase {
    Loading,
    Ready,
    Failed,
}

/**
 * The header of a section of a date ordered list (the Flutter `recencyBucket`). The view writes the words in its own
 * language: "Today", "Yesterday", "This Week", "Last Week", "This Month", "Last Month", or the month name, with the year
 * when it is not the current one. Calendar days are local time.
 */
public sealed interface RecencyBucket {
    /** Read today. */
    public data object Today : RecencyBucket

    /** Read yesterday. */
    public data object Yesterday : RecencyBucket

    /** Read earlier this ISO week. */
    public data object ThisWeek : RecencyBucket

    /** Read in the previous ISO week. */
    public data object LastWeek : RecencyBucket

    /** Read earlier this month. */
    public data object ThisMonth : RecencyBucket

    /** Read last month. */
    public data object LastMonth : RecencyBucket

    /** An earlier month. [month] counts from 1. [showYear] is false for a month of the current year. */
    public data class Month(
        val year: Int,
        val month: Int,
        val showYear: Boolean,
    ) : RecencyBucket
}

/** A chapter other than the one a title's row shows, listed when the row is expanded. */
public data class HistoryChapterRow(
    val chapterId: String,
    val chapterLabel: String,
    val timestampEpochMillis: Long,
    /** Shown progress, 0 to 1000: a finished chapter reads 1000 whatever was saved. */
    val progressPermille: Int,
)

/**
 * One title of the list: the furthest chapter the reader opened, as the Flutter list shows it. [key] is the stable key of
 * the lazy list and names the title in every event.
 */
public data class HistoryRow(
    val key: String,
    val series: SeriesRef,
    val title: String,
    val sourceLabel: String,
    val cover: ImageRef?,
    val chapterId: String,
    val chapterLabel: String,
    /** When the row's chapter was read: the time it is bucketed and ordered by. */
    val timestampEpochMillis: Long,
    /** Shown progress, 0 to 1000. */
    val progressPermille: Int,
    val isNovel: Boolean,
    /** Whether the title is saved, from `LibraryRepository.observeSavedKeys`, so the row can say so and the Library facet can filter. */
    val inLibrary: Boolean,
    /** How many other chapters of the title have a row. */
    val otherChapterCount: Int,
    /** The other chapters, newest first, only while the row is expanded; empty otherwise. */
    val otherChapters: List<HistoryChapterRow> = emptyList(),
    val expanded: Boolean = false,
    /** The cover is hidden behind a blur until the reader taps it (the content rule for the title says Blur). */
    val coverBlurred: Boolean = false,
)

/** A header and the rows under it. [bucket] is null for the one headerless list a title order or Group by Date off gives. */
public data class HistorySection(
    val bucket: RecencyBucket?,
    val rows: List<HistoryRow>,
)

/** A source with titles in History, for the source pills. */
public data class HistorySourcePill(
    val sourceId: String,
    val label: String,
    val titleCount: Int,
)

/** What narrows the list. */
public data class HistoryFilters(
    val libraryScope: HistoryLibraryScope = HistoryLibraryScope.Any,
    val contentType: LibraryContentType = LibraryContentType.All,
    val sourceIds: Set<String> = emptySet(),
    val downloadedOnly: Boolean = false,
) {
    /** True when any facet narrows the list. */
    val isNarrowing: Boolean
        get() = libraryScope != HistoryLibraryScope.Any || contentType != LibraryContentType.All || sourceIds.isNotEmpty() || downloadedOnly
}

/** Titles per facet pill, each title counted once, over the titles the content rules show. */
public data class HistoryFacetCounts(
    val inLibrary: Int = 0,
    val notInLibrary: Int = 0,
    val downloaded: Int = 0,
    val comics: Int = 0,
    val novels: Int = 0,
)

/** Why the list is empty, when it is. */
public enum class HistoryEmptyReason {
    /** Nothing was read yet. */
    NoHistory,

    /** Something narrows the list and no title passes. */
    NoMatches,
}

/** What a removal took out, for the Undo the view offers once. */
public enum class HistoryUndoKind {
    Chapter,
    Title,
    Range,
}

/** An Undo on offer. The view shows it once, with [removedRows], and sends `UndoRemoval(id)` or `UndoDismissed(id)`. */
public data class HistoryUndo(
    val id: Long,
    val kind: HistoryUndoKind,
    val removedRows: Int,
)

/** Where the History asks the navigation layer to go. */
public sealed interface HistoryDestination {
    /** Opens the page of a title. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : HistoryDestination

    /** Opens the reader at a chapter. The reader slice restores the saved position from history. */
    public data class OpenChapter(
        val chapter: ChapterRef,
    ) : HistoryDestination
}

/** Everything the History tab shows. */
public data class HistoryUiState(
    val phase: HistoryPhase = HistoryPhase.Loading,
    val sections: List<HistorySection> = emptyList(),
    /** Titles shown, for the header. */
    val titleCount: Int = 0,
    val sortOrder: HistorySortOrder = HistorySortOrder.LastRead,
    val groupByDate: Boolean = true,
    /** Start History on Downloaded when the device has no connection and something is downloaded. It is saved. */
    val openDownloadedWhenOffline: Boolean = true,
    /** The text of the search, echoed. Matches the title and the chapter label ignoring case. */
    val search: String = "",
    val filters: HistoryFilters = HistoryFilters(),
    val sourcePills: List<HistorySourcePill> = emptyList(),
    val facetCounts: HistoryFacetCounts = HistoryFacetCounts(),
    val emptyReason: HistoryEmptyReason? = null,
    val undo: HistoryUndo? = null,
    val chapterChoices: ChapterChoices? = null,
    val error: ScreenError? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<HistoryDestination>? = null,
)

/** What the reader can do on the History tab. A title is named by its [HistoryRow.key]. */
public sealed interface HistoryEvent {
    /** The search text changed. */
    public data class Search(
        val text: String,
    ) : HistoryEvent

    /** Chooses the order of the list. It is saved. */
    public data class SetSortOrder(
        val order: HistorySortOrder,
    ) : HistoryEvent

    /** Turns the date headers on or off. It is saved. */
    public data class SetGroupByDate(
        val enabled: Boolean,
    ) : HistoryEvent

    /** Turns starting on Downloaded while offline on or off. It is saved. */
    public data class SetOpenDownloadedWhenOffline(
        val enabled: Boolean,
    ) : HistoryEvent

    /** Narrows the list to saved titles, unsaved ones, or neither. */
    public data class SetLibraryScope(
        val scope: HistoryLibraryScope,
    ) : HistoryEvent

    /** Narrows the list to comics or novels. */
    public data class SetContentType(
        val type: LibraryContentType,
    ) : HistoryEvent

    /** Adds a source to the source filter, or takes it out. */
    public data class ToggleSource(
        val sourceId: String,
    ) : HistoryEvent

    /** Narrows the list to titles with a downloaded chapter. */
    public data class SetDownloadedOnly(
        val enabled: Boolean,
    ) : HistoryEvent

    /** Drops the facets and the search. */
    public data object ClearFilters : HistoryEvent

    /** Opens the title's row chapter exactly as saved (the Flutter `openHistoryEntry`). */
    public data class Open(
        val key: String,
    ) : HistoryEvent

    /** The resume action: opens the chapter to continue at, one past a chapter the reader finished. */
    public data class Resume(
        val key: String,
    ) : HistoryEvent

    /** Opens one of the other chapters of a title exactly as saved. */
    public data class OpenChapter(
        val key: String,
        val chapterId: String,
    ) : HistoryEvent

    /** Opens the page of the title of a row. */
    public data class OpenSeries(
        val key: String,
    ) : HistoryEvent

    /** Taps a blurred cover to show it, for the rest of the screen. */
    public data class RevealCover(
        val key: String,
    ) : HistoryEvent

    /** Shows or hides the other chapters of a title. */
    public data class ToggleExpanded(
        val key: String,
    ) : HistoryEvent

    /** Removes the row of one chapter. */
    public data class RemoveChapter(
        val key: String,
        val chapterId: String,
    ) : HistoryEvent

    /** Removes every row of a title. */
    public data class RemoveTitle(
        val key: String,
    ) : HistoryEvent

    /** Clears a range. The view confirms first. */
    public data class Clear(
        val range: HistoryClearRange,
    ) : HistoryEvent

    /** Takes the Undo: restores the rows of removal [id]. */
    public data class UndoRemoval(
        val id: Long,
    ) : HistoryEvent

    /** The Undo was not taken: the removal can be forgotten. */
    public data class UndoDismissed(
        val id: Long,
    ) : HistoryEvent

    /** Answers the chapter question with a chapter. */
    public data class ChooseChapter(
        val chapterId: String,
    ) : HistoryEvent

    /** Closes the chapter question without choosing. */
    public data object DismissChapterChoices : HistoryEvent

    /** Reads History again after a failure. */
    public data object Retry : HistoryEvent

    /** The screen is shown (Android: the lifecycle reached started; Apple: the view appeared). It then reads History afresh. */
    public data object ScreenStarted : HistoryEvent

    /** The screen is hidden or another screen is on top of it: History and the saved titles are not read until it is shown again. */
    public data object ScreenStopped : HistoryEvent

    /** The view showed message [id] once. */
    public data class MessageShown(
        val id: Long,
    ) : HistoryEvent

    /** The view acted on navigation request [id]. */
    public data class NavHandled(
        val id: Long,
    ) : HistoryEvent
}
