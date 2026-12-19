package moe.boundless.desktop.ui.history

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterChoice
import moe.boundless.core.model.library.ChapterChoices
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.feature.history.HistoryChapterRow
import moe.boundless.feature.history.HistoryDestination
import moe.boundless.feature.history.HistoryEmptyReason
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.HistorySourcePill
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryUndo
import moe.boundless.feature.history.HistoryUndoKind
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryRulesTest {
    private fun row(
        key: String = "a:1",
        blurred: Boolean = false,
        others: Int = 0,
        expanded: Boolean = false,
    ) = HistoryRow(
        key = key,
        series = SeriesRef("a", key.substringAfter(':')),
        title = "Title $key",
        sourceLabel = "Source",
        cover = null,
        chapterId = "c9",
        chapterLabel = "Chapter 9",
        timestampEpochMillis = 1_000L,
        progressPermille = 420,
        isNovel = false,
        inLibrary = false,
        otherChapterCount = others,
        expanded = expanded,
        coverBlurred = blurred,
    )

    private val chapter = HistoryChapterRow("c3", "Chapter 3", 500L, 1000)

    @Test
    fun `a destination becomes the page that shows it`() {
        assertEquals(Route.Series("a", "1"), HistoryDestination.OpenSeries(SeriesRef("a", "1")).toRoute())
        assertEquals(
            Route.Reader("a", "1", "c4"),
            HistoryDestination.OpenChapter(ChapterRef(SeriesRef("a", "1"), "c4")).toRoute(),
        )
    }

    @Test
    fun `rows win over everything, then the error, then a decided empty state, and the rest is progress`() {
        val rows = listOf(HistorySection(RecencyBucket.Today, listOf(row())))
        val error = ScreenError("No.", ErrorKind.Storage)
        assertEquals(HistoryBody.Sections, BodyRules.bodyOf(HistoryUiState(sections = rows, error = error)))
        assertEquals(HistoryBody.Failed(error), BodyRules.bodyOf(HistoryUiState(error = error)))
        assertEquals(
            HistoryBody.Empty(HistoryEmptyReason.NoHistory),
            BodyRules.bodyOf(HistoryUiState(phase = HistoryPhase.Ready, emptyReason = HistoryEmptyReason.NoHistory)),
        )
        assertEquals(HistoryBody.Loading, BodyRules.bodyOf(HistoryUiState()))
    }

    @Test
    fun `the count in the header exists only while there is a list`() {
        val rows = listOf(HistorySection(RecencyBucket.Today, listOf(row())))
        assertEquals(7, BodyRules.headerCount(HistoryUiState(sections = rows, titleCount = 7)))
        assertNull(BodyRules.headerCount(HistoryUiState(titleCount = 7)))
        assertEquals("1 title", HistoryText.titles(1))
        assertEquals("0 titles", HistoryText.titles(0))
        assertEquals("12 titles", HistoryText.titles(12))
    }

    @Test
    fun `an empty search says there is nothing to read, and a narrowed one offers to clear`() {
        val none = EmptyRules.of(HistoryEmptyReason.NoHistory, "")
        assertEquals("Nothing read yet.", none.title)
        assertFalse(none.offersClear)

        val byFilters = EmptyRules.of(HistoryEmptyReason.NoMatches, "  ")
        assertEquals("Nothing in your history matches these filters.", byFilters.body)
        assertTrue(byFilters.offersClear)

        val bySearch = EmptyRules.of(HistoryEmptyReason.NoMatches, "tower")
        assertEquals("Nothing in your history matches that search.", bySearch.body)
        assertTrue(bySearch.offersClear)
    }

    @Test
    fun `progress is clamped and the percent rounds half up`() {
        assertEquals(0.42f, RowRules.progressFraction(420))
        assertEquals(0f, RowRules.progressFraction(-5))
        assertEquals(1f, RowRules.progressFraction(4000))
        assertEquals(42, RowRules.progressPercent(420))
        assertEquals(43, RowRules.progressPercent(425))
        assertEquals(42, RowRules.progressPercent(424))
        assertEquals(100, RowRules.progressPercent(1000))
        assertEquals(0, RowRules.progressPercent(-1))
    }

    @Test
    fun `a click opens the chapter, and a blurred cover is shown first`() {
        assertEquals(HistoryEvent.Open("a:1"), RowRules.tap(row()))
        assertEquals(HistoryEvent.RevealCover("a:1"), RowRules.tap(row(blurred = true)))
        assertEquals("Open this chapter", RowRules.clickLabel(row()))
        assertEquals("Show the cover", RowRules.clickLabel(row(blurred = true)))
    }

    @Test
    fun `only a title with other chapters has a toggle, and it counts them`() {
        assertFalse(RowRules.showsToggle(row()))
        assertTrue(RowRules.showsToggle(row(others = 2)))
        assertEquals("Show 2 other chapters", RowRules.toggleLabel(row(others = 2)))
        assertEquals("Show 1 other chapter", RowRules.toggleLabel(row(others = 1)))
        assertEquals("Hide 3 other chapters", RowRules.toggleLabel(row(others = 3, expanded = true)))
        assertEquals("Hide 1 other chapter", RowRules.toggleLabel(row(others = 1, expanded = true)))
    }

    @Test
    fun `an other chapter opens as saved and a repeated chapter id still has its own key`() {
        assertEquals(HistoryEvent.OpenChapter("a:1", "c3"), RowRules.openOther(row(), chapter))
        assertEquals("0:c3", RowRules.subRowKey(0, chapter))
        assertEquals("1:c3", RowRules.subRowKey(1, chapter))
    }

    @Test
    fun `the menu of a row lists the five actions and the copy, each sending its event`() {
        val sent = mutableListOf<HistoryEvent>()
        val copied = mutableListOf<String>()
        val entries = RowMenus.entriesOf(row(), sent::add, copied::add)

        assertEquals(
            listOf("Open", "Resume", "Open title page", "Remove this chapter", "Remove title", "Copy title"),
            entries.map { it.label },
        )
        entries.forEach { it.onClick() }

        assertEquals(
            listOf(
                HistoryEvent.Open("a:1"),
                HistoryEvent.Resume("a:1"),
                HistoryEvent.OpenSeries("a:1"),
                HistoryEvent.RemoveChapter("a:1", "c9"),
                HistoryEvent.RemoveTitle("a:1"),
            ),
            sent,
        )
        assertEquals(listOf("Title a:1"), copied)
    }

    @Test
    fun `the menu of an other chapter opens or removes that chapter and not the one the row shows`() {
        val sent = mutableListOf<HistoryEvent>()
        val entries = RowMenus.subEntriesOf(row(), chapter, sent::add)

        assertEquals(listOf("Open", "Remove this chapter"), entries.map { it.label })
        entries.forEach { it.onClick() }

        assertEquals(listOf(HistoryEvent.OpenChapter("a:1", "c3"), HistoryEvent.RemoveChapter("a:1", "c3")), sent)
    }

    @Test
    fun `typing is sent only when it differs from what the holder searches, and clearing is sent at once`() {
        assertNull(HistorySearchRules.eventFor("tower", "tower"))
        assertNull(HistorySearchRules.eventFor("  tower ", "tower"))
        assertEquals(HistoryEvent.Search("tower"), HistorySearchRules.eventFor(" tower ", ""))
        assertEquals(HistoryEvent.Search(""), HistorySearchRules.eventFor("", "tower"))
        assertEquals(350L, HistorySearchRules.delayMillis("tower"))
        assertEquals(0L, HistorySearchRules.delayMillis(""))
        assertEquals(0L, HistorySearchRules.delayMillis("   "))
    }

    @Test
    fun `the clear menu lists the four ranges, each with a sentence that says what goes`() {
        assertEquals(
            listOf("Last 2 hours", "Today", "Not in library", "Everything"),
            ClearRules.ranges.map(HistoryText::clearRange),
        )
        assertEquals("Your whole reading history.", HistoryText.clearDetail(HistoryClearRange.Everything))
        assertEquals("Everything read since midnight.", HistoryText.clearDetail(HistoryClearRange.Today))
    }

    @Test
    fun `an offer says removed after a removal and cleared after a clear, in the singular for one`() {
        assertEquals("Removed 1 chapter from history", UndoRules.textOf(HistoryUndo(1, HistoryUndoKind.Chapter, 1)))
        assertEquals("Removed 3 chapters from history", UndoRules.textOf(HistoryUndo(1, HistoryUndoKind.Title, 3)))
        assertEquals("Cleared 1 chapter from history", UndoRules.textOf(HistoryUndo(1, HistoryUndoKind.Range, 1)))
        assertEquals("Cleared 40 chapters from history", UndoRules.textOf(HistoryUndo(1, HistoryUndoKind.Range, 40)))
    }

    @Test
    fun `the chapter question opens a little above the closest match`() {
        fun choices(highlight: String?) =
            ChapterChoices("T", "Chapter 9", false, List(10) { ChapterChoice("c$it", "Chapter $it") }, highlight)
        assertEquals(0, ChapterChoiceRules.firstVisibleIndex(choices(null)))
        assertEquals(0, ChapterChoiceRules.firstVisibleIndex(choices("c1")))
        assertEquals(5, ChapterChoiceRules.firstVisibleIndex(choices("c7")))
        assertEquals(0, ChapterChoiceRules.firstVisibleIndex(choices("gone")))
        assertEquals("3:c3", ChapterChoiceRules.itemKey(3, "c3"))
    }

    @Test
    fun `the headers read as the words of the app and a month of another year carries its year`() {
        assertEquals("Today", HistoryText.bucket(RecencyBucket.Today))
        assertEquals("This Week", HistoryText.bucket(RecencyBucket.ThisWeek))
        assertEquals("Last Month", HistoryText.bucket(RecencyBucket.LastMonth))
        assertEquals("March", HistoryText.bucket(RecencyBucket.Month(2026, 3, showYear = false)))
        assertEquals("March 2025", HistoryText.bucket(RecencyBucket.Month(2025, 3, showYear = true)))
        assertEquals("December", HistoryText.bucket(RecencyBucket.Month(2025, 12, showYear = false)))
        // A month the holder cannot send is still a word, never a blank header.
        assertEquals("January", HistoryText.bucket(RecencyBucket.Month(2025, 0, showYear = false)))
        assertEquals("December", HistoryText.bucket(RecencyBucket.Month(2025, 13, showYear = false)))
    }

    @Test
    fun `the cells are a header for each dated section and a row for each title, and no key repeats`() {
        val a = row("a:1")
        val b = row("a:2")
        val sections =
            listOf(
                HistorySection(RecencyBucket.Today, listOf(a, b)),
                HistorySection(RecencyBucket.Month(2025, 3, showYear = true), listOf(row("b:9"), a)),
            )

        val items = HistoryItems.of(sections)

        assertEquals(listOf("h:today", "r:a:1", "r:a:2", "h:month_2025_3", "r:b:9"), items.map { it.key })
        assertEquals(items.size, items.map { it.key }.toSet().size)
        assertEquals(listOf(true, false, false, true, false), items.map { it.fullWidth })
        assertEquals(listOf("header", "row", "row", "header", "row"), items.map { it.contentType })
        assertTrue((items.first() as HistoryListItem.Header).first)
        assertFalse((items[3] as HistoryListItem.Header).first)
        assertEquals("March 2025", (items[3] as HistoryListItem.Header).label)
    }

    @Test
    fun `a flat list has no headers`() {
        val items = HistoryItems.of(listOf(HistorySection(null, listOf(row("a:1"), row("a:2")))))

        assertEquals(listOf("r:a:1", "r:a:2"), items.map { it.key })
    }

    @Test
    fun `the list starts again from its top only when the query changes and not when a row does`() {
        val base = HistoryUiState(phase = HistoryPhase.Ready, sections = listOf(HistorySection(null, listOf(row()))))
        val rowsChanged = base.copy(sections = listOf(HistorySection(null, listOf(row(), row("a:2")))), titleCount = 2)

        assertEquals(QueryKey.of(base), QueryKey.of(rowsChanged))
        assertTrue(QueryKey.of(base) != QueryKey.of(base.copy(search = "x")))
        assertTrue(QueryKey.of(base) != QueryKey.of(base.copy(sortOrder = HistorySortOrder.Progress)))
        assertTrue(QueryKey.of(base) != QueryKey.of(base.copy(groupByDate = false)))
        assertTrue(QueryKey.of(base) != QueryKey.of(base.copy(filters = HistoryFilters(downloadedOnly = true))))
    }

    @Test
    fun `the sheet offers a pill only when it would keep a title or is on`() {
        val none = HistoryFacetCounts()
        assertTrue(SheetRules.libraryPills(HistoryFilters(), none).isEmpty())
        assertTrue(SheetRules.typePills(HistoryFilters(), none).isEmpty())

        val counts = HistoryFacetCounts(inLibrary = 3, notInLibrary = 0, downloaded = 2, comics = 4, novels = 0)
        val pills = SheetRules.libraryPills(HistoryFilters(), counts)
        assertEquals(listOf("In library", "Downloaded"), pills.map { it.label })
        assertEquals(listOf(3, 2), pills.map { it.count })
        // Comics against novels means something only with both in the list.
        assertTrue(SheetRules.typePills(HistoryFilters(), counts).isEmpty())
        assertEquals(
            listOf("Comics", "Novels"),
            SheetRules.typePills(HistoryFilters(), counts.copy(novels = 1)).map { it.label },
        )
    }

    @Test
    fun `a pill that is on stays offered so it can be turned off, and a second click turns it off`() {
        val scope = HistoryFilters(libraryScope = HistoryLibraryScope.NotInLibrary)
        val pill = SheetRules.libraryPills(scope, HistoryFacetCounts()).single()
        assertTrue(pill.selected)
        assertEquals(HistoryEvent.SetLibraryScope(HistoryLibraryScope.Any), pill.event)

        val off = SheetRules.libraryPills(HistoryFilters(), HistoryFacetCounts(inLibrary = 1)).single()
        assertFalse(off.selected)
        assertEquals(HistoryEvent.SetLibraryScope(HistoryLibraryScope.InLibrary), off.event)

        val type = SheetRules.typePills(HistoryFilters(contentType = LibraryContentType.Novels), HistoryFacetCounts()).single()
        assertEquals(HistoryEvent.SetContentType(LibraryContentType.All), type.event)

        val downloaded = SheetRules.libraryPills(HistoryFilters(downloadedOnly = true), HistoryFacetCounts()).single()
        assertEquals(HistoryEvent.SetDownloadedOnly(false), downloaded.event)
    }

    @Test
    fun `reset drops the facets and keeps the search`() {
        val filters =
            HistoryFilters(
                libraryScope = HistoryLibraryScope.InLibrary,
                contentType = LibraryContentType.Comics,
                sourceIds = setOf("a", "b"),
                downloadedOnly = true,
            )

        assertTrue(SheetRules.canReset(filters))
        assertFalse(SheetRules.canReset(HistoryFilters()))
        assertEquals(
            listOf(
                HistoryEvent.SetLibraryScope(HistoryLibraryScope.Any),
                HistoryEvent.SetContentType(LibraryContentType.All),
                HistoryEvent.SetDownloadedOnly(false),
                HistoryEvent.ToggleSource("a"),
                HistoryEvent.ToggleSource("b"),
            ),
            SheetRules.resetEvents(filters),
        )
        assertTrue(SheetRules.resetEvents(HistoryFilters()).isEmpty())
    }

    @Test
    fun `the sources group needs more than one source or one that is on, and shows a dozen before show all`() {
        val pills = List(14) { HistorySourcePill("s$it", "Source $it", 1) }

        assertFalse(SheetRules.showsSources(emptyList(), HistoryFilters()))
        assertFalse(SheetRules.showsSources(pills.take(1), HistoryFilters()))
        assertTrue(SheetRules.showsSources(pills.take(2), HistoryFilters()))
        assertTrue(SheetRules.showsSources(pills.take(1), HistoryFilters(sourceIds = setOf("s0"))))

        assertEquals(12, SheetRules.sourcesShown(pills, HistoryFilters(), showAll = false).size)
        assertEquals(14, SheetRules.sourcesShown(pills, HistoryFilters(), showAll = true).size)
        // A source that is on shows even past the dozen.
        assertEquals(13, SheetRules.sourcesShown(pills, HistoryFilters(sourceIds = setOf("s13")), showAll = false).size)
        assertTrue(SheetRules.hasMoreSources(pills))
        assertFalse(SheetRules.hasMoreSources(pills.take(12)))
    }

    @Test
    fun `the five orders and their words`() {
        assertEquals(
            listOf("Last read", "Oldest read", "Title A to Z", "Title Z to A", "Progress"),
            SheetRules.orders.map(HistoryText::order),
        )
        assertEquals(HistorySortOrder.entries, SheetRules.orders)
        assertEquals("One flat list", SheetRules.groupSupporting(false))
    }

    @Test
    fun `a glass row is a little taller than a flat one and the other chapters start where the title does`() {
        assertEquals(46, RowRecipes.coverWidthDp(true))
        assertEquals(38, RowRecipes.coverWidthDp(false))
        assertEquals(12 + 46 + 14, RowRecipes.subIndentDp(true))
        assertEquals(14 + 38 + 12, RowRecipes.subIndentDp(false))
    }
}
