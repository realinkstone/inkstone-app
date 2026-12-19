package moe.boundless.desktop.ui.history

import androidx.compose.runtime.Immutable
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.desktop.ui.common.MenuEntry
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.feature.history.HistoryChapterRow
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.HistoryEmptyReason
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.HistorySourcePill
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryUndo
import moe.boundless.feature.history.HistoryUndoKind
import moe.boundless.feature.history.RecencyBucket

/** The page a destination of the holder opens. A chapter opens the reader, which restores the saved place from history. */
internal fun HistoryDestination.toRoute(): Route =
    when (this) {
        is HistoryDestination.OpenSeries -> Route.Series(series.sourceId, series.mangaId)
        is HistoryDestination.OpenChapter -> Route.Reader(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
    }

/** What fills the area under the field. */
@Immutable
internal sealed interface HistoryBody {
    /** The list is on its way: a progress indicator, never a blank. */
    data object Loading : HistoryBody

    /** The read failed and nothing is kept: the error with Try again. */
    data class Failed(
        val error: ScreenError,
    ) : HistoryBody

    /** The list is empty for [reason]. */
    data class Empty(
        val reason: HistoryEmptyReason,
    ) : HistoryBody

    /** The sections. */
    data object Sections : HistoryBody
}

/** Which body the state asks for. */
internal object BodyRules {
    /**
     * Rows win whenever there are some. Without rows an error shows Try again, a decided empty reason shows its state, and anything
     * else is undecided: the holder has not read yet, so the view shows progress.
     */
    fun bodyOf(state: HistoryUiState): HistoryBody {
        val error = state.error
        val reason = state.emptyReason
        return when {
            state.sections.isNotEmpty() -> HistoryBody.Sections
            error != null -> HistoryBody.Failed(error)
            reason != null -> HistoryBody.Empty(reason)
            else -> HistoryBody.Loading
        }
    }

    /** The count under the title: the titles shown, or null while there is no list to count. */
    fun headerCount(state: HistoryUiState): Int? = if (state.sections.isNotEmpty()) state.titleCount else null
}

/** The words of one empty state, and whether it offers to clear the filters. */
@Immutable
internal data class EmptySpec(
    val title: String,
    val body: String,
    val offersClear: Boolean,
)

/** Which empty state a reason shows. */
internal object EmptyRules {
    /** A search that matches nothing says so; any other narrowing says "these filters". */
    fun of(
        reason: HistoryEmptyReason,
        search: String,
    ): EmptySpec =
        when (reason) {
            HistoryEmptyReason.NoHistory -> {
                EmptySpec(HistoryText.EMPTY_NONE, HistoryText.EMPTY_NONE_BODY, offersClear = false)
            }

            HistoryEmptyReason.NoMatches -> {
                EmptySpec(
                    HistoryText.EMPTY_MATCH,
                    if (search.isBlank()) HistoryText.EMPTY_MATCH_FILTERS else HistoryText.EMPTY_MATCH_SEARCH,
                    offersClear = true,
                )
            }
        }
}

/** The pure rules of one row: what it shows and what a click sends. */
internal object RowRules {
    private const val FULL_PERMILLE = 1000
    private const val PERMILLE_PER_PERCENT = 10

    /** The bar's fill, 0 to 1, from the shown progress in permille. */
    fun progressFraction(permille: Int): Float = permille.coerceIn(0, FULL_PERMILLE).toFloat() / FULL_PERMILLE

    /** The whole percent the row says, rounded half up. */
    fun progressPercent(permille: Int): Int = (permille.coerceIn(0, FULL_PERMILLE) + PERMILLE_PER_PERCENT / 2) / PERMILLE_PER_PERCENT

    /** A click on the row: a blurred cover is shown first, and the next click opens the chapter. */
    fun tap(row: HistoryRow): HistoryEvent = if (row.coverBlurred) HistoryEvent.RevealCover(row.key) else HistoryEvent.Open(row.key)

    /** What a click does, in words, for a screen reader. */
    fun clickLabel(row: HistoryRow): String = if (row.coverBlurred) HistoryText.ROW_REVEAL else HistoryText.ROW_OPEN

    /** The expand toggle shows only for a title that has other chapters. */
    fun showsToggle(row: HistoryRow): Boolean = row.otherChapterCount > 0

    /** What the toggle says to a screen reader. */
    fun toggleLabel(row: HistoryRow): String =
        if (row.expanded) HistoryText.hideOthers(row.otherChapterCount) else HistoryText.showOthers(row.otherChapterCount)

    /** A click on one of the other chapters opens that chapter exactly as saved. */
    fun openOther(
        row: HistoryRow,
        chapter: HistoryChapterRow,
    ): HistoryEvent = HistoryEvent.OpenChapter(row.key, chapter.chapterId)

    /** The key of a sub row. The position joins it, because a store could repeat a chapter id and a lazy key must be unique. */
    fun subRowKey(
        index: Int,
        chapter: HistoryChapterRow,
    ): String = "$index:${chapter.chapterId}"
}

/** The right click menus of a row and of one of its other chapters. */
internal object RowMenus {
    /** Open, Resume, the title page, the removals and Copy title, in this order. */
    fun entriesOf(
        row: HistoryRow,
        send: (HistoryEvent) -> Unit,
        onCopy: (String) -> Unit,
    ): List<MenuEntry> =
        listOf(
            MenuEntry(HistoryText.MENU_OPEN) { send(HistoryEvent.Open(row.key)) },
            MenuEntry(HistoryText.MENU_RESUME) { send(HistoryEvent.Resume(row.key)) },
            MenuEntry(HistoryText.MENU_OPEN_SERIES) { send(HistoryEvent.OpenSeries(row.key)) },
            MenuEntry(HistoryText.MENU_REMOVE_CHAPTER) { send(HistoryEvent.RemoveChapter(row.key, row.chapterId)) },
            MenuEntry(HistoryText.MENU_REMOVE_TITLE) { send(HistoryEvent.RemoveTitle(row.key)) },
            MenuEntry(HistoryText.MENU_COPY) { onCopy(row.title) },
        )

    /** Open and Remove for one of the other chapters of a title. */
    fun subEntriesOf(
        row: HistoryRow,
        chapter: HistoryChapterRow,
        send: (HistoryEvent) -> Unit,
    ): List<MenuEntry> =
        listOf(
            MenuEntry(HistoryText.MENU_OPEN) { send(RowRules.openOther(row, chapter)) },
            MenuEntry(HistoryText.MENU_REMOVE_CHAPTER) { send(HistoryEvent.RemoveChapter(row.key, chapter.chapterId)) },
        )
}

/** The History search: the field keeps its own text and tells the holder when the text settles or is submitted. */
internal object HistorySearchRules {
    /** How long the text rests before it is sent. Clearing is sent at once. */
    const val SETTLE_MILLIS: Long = 350

    /** The event for [typed], or null when the holder already searches for it. Surrounding spaces do not count. */
    fun eventFor(
        typed: String,
        current: String,
    ): HistoryEvent.Search? {
        val text = typed.trim()
        return if (text == current.trim()) null else HistoryEvent.Search(text)
    }

    /** How long to wait before sending [typed]: no wait for an empty field, so clearing the field clears the search at once. */
    fun delayMillis(typed: String): Long = if (typed.isBlank()) 0 else SETTLE_MILLIS
}

/** The Clear history menu: the four ranges, each confirmed before anything is removed. */
internal object ClearRules {
    /** The ranges in the order the menu lists them. */
    val ranges: List<HistoryClearRange> = HistoryClearRange.entries
}

/** The rules of the Undo offer. */
internal object UndoRules {
    /** How long the offer stays before it is let go. */
    const val VISIBLE_MILLIS: Long = 10_000

    /** A removal says it removed chapters, a clear says it cleared them. */
    fun textOf(undo: HistoryUndo): String =
        when (undo.kind) {
            HistoryUndoKind.Chapter, HistoryUndoKind.Title -> HistoryText.removed(undo.removedRows)
            HistoryUndoKind.Range -> HistoryText.cleared(undo.removedRows)
        }
}

/** The rules of the chapter question's list. */
internal object ChapterChoiceRules {
    private const val CONTEXT_ROWS = 2

    /** The key of the chapter at [index]. The position is part of it, because a source may repeat an id. */
    fun itemKey(
        index: Int,
        chapterId: String,
    ): String = "$index:$chapterId"

    /** Where the list opens: a little above the closest match, so it is in view, or the top when none is highlighted. */
    fun firstVisibleIndex(choices: ChapterChoices): Int {
        val highlight = choices.highlightChapterId ?: return 0
        val at = choices.choices.indexOfFirst { it.chapterId == highlight }
        return if (at < 0) 0 else (at - CONTEXT_ROWS).coerceAtLeast(0)
    }
}

/**
 * What the list is asked for. When it changes the list starts again from its top, because another order, filter or search is
 * another list. The rows are not part of it: a row changing under the reader's pointer must not move the list.
 */
@Immutable
internal data class QueryKey(
    val sortOrder: HistorySortOrder,
    val groupByDate: Boolean,
    val search: String,
    val filters: HistoryFilters,
) {
    companion object {
        fun of(state: HistoryUiState): QueryKey = QueryKey(state.sortOrder, state.groupByDate, state.search, state.filters)
    }
}

/** One pill of the sheet: what it says, whether it is on and what a click sends. */
@Immutable
internal data class PillSpec(
    val key: String,
    val label: String,
    val count: Int,
    val selected: Boolean,
    val event: HistoryEvent,
)

/** The rules of the sort and filter sheet: which controls show, which are on and what each sends. */
internal object SheetRules {
    /** How many source pills show before "Show all sources". Pills that are on always show. */
    const val SOURCE_LIMIT: Int = 12

    /** The five orders, in the order the holder lists them. */
    val orders: List<HistorySortOrder> = HistorySortOrder.entries

    /** What the Group by date switch says under its label. */
    fun groupSupporting(groupByDate: Boolean): String = if (groupByDate) HistoryText.SHEET_GROUP_ON else HistoryText.SHEET_GROUP_OFF

    /** Reset shows while any facet narrows the list. */
    fun canReset(filters: HistoryFilters): Boolean = filters.isNarrowing

    /**
     * The events that drop every facet and leave the search as it is. The holder's `ClearFilters` also empties the search, so the
     * sheet sends these instead.
     */
    fun resetEvents(filters: HistoryFilters): List<HistoryEvent> =
        buildList {
            if (filters.libraryScope != HistoryLibraryScope.Any) add(HistoryEvent.SetLibraryScope(HistoryLibraryScope.Any))
            if (filters.contentType != LibraryContentType.All) add(HistoryEvent.SetContentType(LibraryContentType.All))
            if (filters.downloadedOnly) add(HistoryEvent.SetDownloadedOnly(false))
            for (sourceId in filters.sourceIds) add(HistoryEvent.ToggleSource(sourceId))
        }

    /**
     * The Library group: In library, Not in library and Downloaded. A pill that would keep nothing is left out, unless it is on, so
     * the reader can always turn a facet off.
     */
    fun libraryPills(
        filters: HistoryFilters,
        counts: HistoryFacetCounts,
    ): List<PillSpec> =
        buildList {
            val scope = filters.libraryScope
            if (counts.inLibrary > 0 || scope == HistoryLibraryScope.InLibrary) {
                add(scopePill(filters, HistoryLibraryScope.InLibrary, counts.inLibrary))
            }
            if (counts.notInLibrary > 0 || scope == HistoryLibraryScope.NotInLibrary) {
                add(scopePill(filters, HistoryLibraryScope.NotInLibrary, counts.notInLibrary))
            }
            if (counts.downloaded > 0 || filters.downloadedOnly) {
                add(
                    PillSpec(
                        key = "downloaded",
                        label = HistoryText.DOWNLOADED,
                        count = counts.downloaded,
                        selected = filters.downloadedOnly,
                        event = HistoryEvent.SetDownloadedOnly(!filters.downloadedOnly),
                    ),
                )
            }
        }

    /** The Type group. Comics against novels only means something with both in the list, unless one is on. */
    fun typePills(
        filters: HistoryFilters,
        counts: HistoryFacetCounts,
    ): List<PillSpec> {
        val both = counts.comics > 0 && counts.novels > 0
        return buildList {
            if (both || filters.contentType == LibraryContentType.Comics) add(typePill(filters, LibraryContentType.Comics, counts.comics))
            if (both || filters.contentType == LibraryContentType.Novels) add(typePill(filters, LibraryContentType.Novels, counts.novels))
        }
    }

    /** The Sources group shows with more than one source, or with a source on, so that it can be turned off. */
    fun showsSources(
        sources: List<HistorySourcePill>,
        filters: HistoryFilters,
    ): Boolean = sources.size > 1 || filters.sourceIds.isNotEmpty()

    /** The source pills to draw: the first [SOURCE_LIMIT], those that are on, and all of them once the reader asked for all. */
    fun sourcesShown(
        sources: List<HistorySourcePill>,
        filters: HistoryFilters,
        showAll: Boolean,
    ): List<HistorySourcePill> =
        if (showAll) {
            sources
        } else {
            sources.filterIndexed { index, pill -> index < SOURCE_LIMIT || pill.sourceId in filters.sourceIds }
        }

    /** The "Show all sources" button exists only when some pill is past the limit. */
    fun hasMoreSources(sources: List<HistorySourcePill>): Boolean = sources.size > SOURCE_LIMIT

    private fun scopePill(
        filters: HistoryFilters,
        scope: HistoryLibraryScope,
        count: Int,
    ): PillSpec {
        val on = filters.libraryScope == scope
        return PillSpec(
            key = "scope-${scope.name}",
            label = HistoryText.scope(scope),
            count = count,
            selected = on,
            // A second click on a pill that is on turns the facet off.
            event = HistoryEvent.SetLibraryScope(if (on) HistoryLibraryScope.Any else scope),
        )
    }

    private fun typePill(
        filters: HistoryFilters,
        type: LibraryContentType,
        count: Int,
    ): PillSpec {
        val on = filters.contentType == type
        return PillSpec(
            key = "type-${type.name}",
            label = HistoryText.type(type),
            count = count,
            selected = on,
            event = HistoryEvent.SetContentType(if (on) LibraryContentType.All else type),
        )
    }
}

/** The content type of a section header, so the grid reuses header compositions for headers only. */
internal const val HEADER_CONTENT_TYPE = "header"

/** The content type of a title's row. */
internal const val ROW_CONTENT_TYPE = "row"

/** One cell of the list. A header spans the whole line and a row takes a column. */
@Immutable
internal sealed interface HistoryListItem {
    /** The key of the cell in the lazy grid. */
    val key: String

    /** The content type of the cell. */
    val contentType: String

    /** Whether the cell spans the full width of the grid. */
    val fullWidth: Boolean

    /** The eyebrow over a day. [first] is true for the first header, which has no gap over it. */
    data class Header(
        val bucket: RecencyBucket,
        val label: String,
        val first: Boolean,
    ) : HistoryListItem {
        override val key: String get() = "h:${BucketRules.nameOf(bucket)}"
        override val contentType: String get() = HEADER_CONTENT_TYPE
        override val fullWidth: Boolean get() = true
    }

    /** The row of one title. */
    data class Entry(
        val row: HistoryRow,
    ) : HistoryListItem {
        override val key: String get() = "r:${row.key}"
        override val contentType: String get() = ROW_CONTENT_TYPE
        override val fullWidth: Boolean get() = false
    }
}

/** Lays the sections out as the cells of one grid. */
internal object HistoryItems {
    /**
     * The cells for [sections], in order. A cell whose key an earlier one already has is dropped, because a lazy grid throws on a
     * repeated key; the holder keeps keys unique, so this only guards the view.
     */
    fun of(sections: List<HistorySection>): List<HistoryListItem> {
        val items = ArrayList<HistoryListItem>(sections.sumOf { it.rows.size + 1 })
        val keys = HashSet<String>()

        fun add(item: HistoryListItem) {
            if (keys.add(item.key)) items += item
        }
        for ((index, section) in sections.withIndex()) {
            val bucket = section.bucket
            if (bucket != null) add(HistoryListItem.Header(bucket, HistoryText.bucket(bucket), first = index == 0))
            for (row in section.rows) add(HistoryListItem.Entry(row))
        }
        return items
    }
}

/** What a section header is called in the key of its cell. */
internal object BucketRules {
    /** A plain name for the key of the header. A month is unique by its year and month. */
    fun nameOf(bucket: RecencyBucket): String =
        when (bucket) {
            RecencyBucket.Today -> "today"
            RecencyBucket.Yesterday -> "yesterday"
            RecencyBucket.ThisWeek -> "this_week"
            RecencyBucket.LastWeek -> "last_week"
            RecencyBucket.ThisMonth -> "this_month"
            RecencyBucket.LastMonth -> "last_month"
            is RecencyBucket.Month -> "month_${bucket.year}_${bucket.month}"
        }
}

/** The numbers of a History row, ported from the Android row. */
internal object RowRecipes {
    /** The cover in Normal and in Liquid Glass. */
    const val COVER_WIDTH_DP = 38
    const val COVER_HEIGHT_DP = 54
    const val COVER_GLASS_WIDTH_DP = 46
    const val COVER_GLASS_HEIGHT_DP = 64

    /** The cover radius in Normal and in Liquid Glass. */
    const val COVER_RADIUS_DP = 4
    const val COVER_GLASS_RADIUS_DP = 12

    /** The padding of a row: start, top, end, bottom. The end is short because the toggle brings its own. */
    val padding: List<Int> = listOf(14, 12, 8, 12)
    val glassPadding: List<Int> = listOf(12, 12, 4, 12)

    /** The gap after the cover. */
    const val COVER_GAP_DP = 12
    const val COVER_GLASS_GAP_DP = 14

    /** The title: 15, and 16 bold tracked -0.2 in Liquid Glass. */
    const val TITLE_SP = 15f
    const val TITLE_GLASS_SP = 16f
    const val TITLE_GLASS_WEIGHT = 700
    const val TITLE_GLASS_TRACKING_SP = -0.2f

    /** The gap under the title. */
    const val TITLE_GAP_DP = 2
    const val TITLE_GLASS_GAP_DP = 4

    /** The relative time line in Normal: 12, muted. */
    const val TIME_SP = 12f

    /** The caps line of Liquid Glass: 10, tracked 1, with the gap over it. */
    const val CAPS_SP = 10f
    const val CAPS_TRACKING_SP = 1f
    const val CAPS_GAP_DP = 6

    /** The chapter label of Liquid Glass: semibold in the text ink at this alpha. */
    const val CHAPTER_GLASS_WEIGHT = 600
    const val CHAPTER_GLASS_INK_ALPHA = 0.72f

    /** The gap between the chapter label and the percent chip. */
    const val CHIP_GAP_DP = 6

    /** The percent chip in Liquid Glass: an etched capsule, its fill and its line as alphas of the glass ink. */
    const val CHIP_FILL_ALPHA = 0.08
    const val CHIP_LINE_ALPHA = 0.14
    const val CHIP_PADDING_X_DP = 8
    const val CHIP_PADDING_Y_DP = 4
    const val CHIP_SP = 10.5f

    /** The bookmark of a title that is in the library. */
    const val IN_LIBRARY_DP = 14

    /** The gap over the thin progress track of a row. */
    const val TRACK_GAP_DP = 6

    fun coverWidthDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GLASS_WIDTH_DP else COVER_WIDTH_DP

    fun coverHeightDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GLASS_HEIGHT_DP else COVER_HEIGHT_DP

    fun coverRadiusDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GLASS_RADIUS_DP else COVER_RADIUS_DP

    fun paddingDp(liquidGlass: Boolean): List<Int> = if (liquidGlass) glassPadding else padding

    fun coverGapDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GLASS_GAP_DP else COVER_GAP_DP

    fun titleSp(liquidGlass: Boolean): Float = if (liquidGlass) TITLE_GLASS_SP else TITLE_SP

    /** The start of the other chapters of an expanded title: where the title starts. */
    fun subIndentDp(liquidGlass: Boolean): Int = paddingDp(liquidGlass)[0] + coverWidthDp(liquidGlass) + coverGapDp(liquidGlass)
}
