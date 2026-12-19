package moe.boundless.feature.reader

import moe.boundless.core.common.ScreenError
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.reader.novel.MarksChapter
import moe.boundless.core.model.reader.novel.NovelMark

/** One row of the chapter sheet. */
public data class ChapterSheetRow(
    val chapterId: String,
    val label: String,
    val numberText: String,
    val isRead: Boolean,
    val isCurrent: Boolean,
    /** The source's countdown text of an early access chapter, or null. */
    val lockedCountdown: String?,
    val scanlator: String?,
    val timeEpochMillis: Long?,
)

/** The two tabs of the chapter sheet. */
public enum class ChapterSheetTab {
    /** The chapter list. */
    Chapters,

    /** The pages of a chapter as thumbnails, for any chapter of the list. */
    Pages,
}

/** What the Pages tab shows for the chapter it is on (the Flutter `_PagesState`). */
public sealed interface ChapterPagesState {
    /** The pages are being fetched. */
    public data object Loading : ChapterPagesState

    /** The pages to draw as thumbnails. [currentPage] is the page being read when this is the open chapter, else null. */
    public data class Ready(
        val pages: List<ImageRef>,
        val currentPage: Int?,
    ) : ChapterPagesState

    /** The chapter is text: "This chapter is text", open it to read. */
    public data object Text : ChapterPagesState

    /** The chapter has no pages. */
    public data object Empty : ChapterPagesState

    /** An early access chapter: "Unlocks in" the time left to [unlockAtEpochMillis]. */
    public data class Locked(
        val unlockAtEpochMillis: Long,
    ) : ChapterPagesState

    /** The pages could not be fetched. `SheetRetryPages` fetches them again past the cache. */
    public data class Failed(
        val error: ScreenError,
    ) : ChapterPagesState
}

/** The chapter the Pages tab is on, with its place among the chapters the sheet lists and the stepper's neighbours. */
public data class ChapterPagesView(
    val chapterId: String,
    val label: String,
    /** The chapter's place from 1, ignoring Hide Read and the search, as the Flutter stepper counts ("3 of 40"). */
    val position: Int,
    val count: Int,
    /** The listed chapter before and after this one, or null at an end. `SheetStepPages` moves to them. */
    val previousId: String?,
    val nextId: String?,
    val state: ChapterPagesState,
)

/** The chapter list inside the reader, with its own search and order, and the Pages tab. */
public data class ChapterSheetState(
    val rows: List<ChapterSheetRow>,
    val query: String = "",
    /** Hide Read, the same switch as the series page's chapter list (`ChapterListPreferences.hideRead`). */
    val hideRead: Boolean = false,
    val order: ChapterOrder = ChapterOrder.OldestFirst,
    /** Index in [rows] of the chapter on screen, or -1 when a filter hides it. */
    val currentRow: Int = -1,
    val tab: ChapterSheetTab = ChapterSheetTab.Chapters,
    /** The Pages tab, once it has been shown. It starts on the chapter on screen and keeps its chapter when the tab is left. */
    val pages: ChapterPagesView? = null,
    /** The thumbnail options of the Pages tab, persisted with the chapter list choices. */
    val thumbSize: PageThumbSize = PageThumbSize.Medium,
    val thumbAspect: PageThumbAspect = PageThumbAspect.Portrait,
    /** The last chapter of the reader's list, which Jump to Latest Chapter opens with `OpenChapterOf`, or null with no chapter. */
    val latestChapterId: String? = null,
)

/** What the Share as Card editor starts from. The template, font, page and name are the view's own and are not kept. */
public data class ShareCardRequest(
    /** The quote after `ExcerptCard.quote`: never blank. */
    val quote: String,
    /** The title of the novel. */
    val title: String,
    /** The label of the chapter the quote is in. */
    val chapterLabel: String,
    /** The colour of the margin and the footer mark: the colour of the mark it was made from, else the reader's mark colour. */
    val accent: MarkColor,
)

/** A sheet or panel in front of the reader. A view shows the one named here and sends `CloseSheet` when it goes. */
public sealed interface ReaderSheet {
    /** The chapter list, with the Pages tab for any chapter. */
    public data class Chapters(
        val state: ChapterSheetState,
    ) : ReaderSheet

    /** The quick reading settings. Its holder is `ReadingSettingsViewModel`. */
    public data object QuickSettings : ReaderSheet

    /** The jump to page dialog of a paged comic. */
    public data class JumpToPage(
        val pageCount: Int,
        val current: Int,
    ) : ReaderSheet

    /** Find in chapter (novels). The hits themselves are in [NovelText.matches]. */
    public data class Find(
        val query: String = "",
        val matchCount: Int = 0,
        /** Index of the hit the reader is on, or -1. */
        val current: Int = -1,
    ) : ReaderSheet

    /**
     * Bookmarks, notes and highlights of the whole title, oldest first (novels). [chapters] is the title's chapters in reading
     * order: the sheet words a row with the label of its chapter, orders By Chapter by it, searches it, and a mark whose chapter
     * is not listed cannot be opened ("Chapter unavailable"). The tab, the sort and the search are the view's own, and
     * `MarksArrangement` decides the rows from them.
     */
    public data class Marks(
        val marks: List<NovelMark>,
        val chapters: List<MarksChapter>,
    ) : ReaderSheet

    /** The page actions of a long press: Reload Chapter, Jump to Page, Share Page. */
    public data class PageActions(
        val chapterId: String,
        val page: Int,
    ) : ReaderSheet

    /**
     * The one time offer to turn on Show Actions On Long Tap, shown by the first long tap of a novel whose text cannot be
     * selected ("Highlight and Add Notes": Turn On, Not Now). Answered by `AcceptSelectionOffer` or `DeclineSelectionOffer`;
     * closing it is declining.
     */
    public data object SelectionOffer : ReaderSheet

    /** The translation of the novel on screen: what it is doing, the original, how the two are shown and stopping. Status lives in `ReaderUiState.translation`. */
    public data object NovelTranslation : ReaderSheet

    /** The Share as Card editor (novels), opened by `ShareAsCard`. The view draws and shares the card. */
    public data class ShareCard(
        val request: ShareCardRequest,
    ) : ReaderSheet
}
