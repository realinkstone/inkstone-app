package moe.boundless.desktop.ui.tabs

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.feature.library.tabs.DayReading
import moe.boundless.feature.library.tabs.StatsUiState
import moe.boundless.feature.library.tabs.UpcomingDay
import moe.boundless.feature.library.tabs.UpcomingEmpty
import moe.boundless.feature.library.tabs.UpcomingRow
import moe.boundless.feature.library.tabs.UpcomingSettingsUiState
import moe.boundless.feature.library.tabs.UpcomingShelfRow
import moe.boundless.feature.library.tabs.UpcomingSourceRow
import moe.boundless.feature.library.tabs.UpcomingUiState
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesGroup
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.feature.library.tabs.UpdatesUndo
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The words and the decisions of the Updates, Upcoming and Stats pages, apart from the drawing. */
class TabsRulesTest {
    // Updates

    @Test
    fun `the updates subtitle counts titles and says all caught up when there are none`() {
        assertNull(UpdatesRules.subtitle(UpdatesUiState()))
        assertEquals("All caught up", UpdatesRules.subtitle(UpdatesUiState(isLoaded = true)))
        assertEquals("1 title with new chapters", UpdatesRules.subtitle(UpdatesUiState(isLoaded = true, total = 1)))
        assertEquals("7 titles with new chapters", UpdatesRules.subtitle(UpdatesUiState(isLoaded = true, total = 7)))
    }

    @Test
    fun `the updates page is loading, empty or a list`() {
        assertEquals(TabBody.Loading, UpdatesRules.bodyOf(UpdatesUiState()))
        assertEquals(TabBody.Empty, UpdatesRules.bodyOf(UpdatesUiState(isLoaded = true)))
        val group = UpdatesGroup(UpdatesDay.Today, listOf(TabsFixtures.libraryRow("a")))
        assertEquals(TabBody.List, UpdatesRules.bodyOf(UpdatesUiState(isLoaded = true, groups = listOf(group), total = 1)))
    }

    @Test
    fun `the lines of the updates are a header for each day and the titles of that day under it`() {
        val groups =
            listOf(
                UpdatesGroup(UpdatesDay.Today, listOf(TabsFixtures.libraryRow("a", 1), TabsFixtures.libraryRow("b", 3))),
                UpdatesGroup(UpdatesDay.Earlier, listOf(TabsFixtures.libraryRow("c"))),
            )

        val lines = UpdatesRules.lines(groups)

        assertEquals(5, lines.size)
        val first = lines[0] as TabListItem.Header
        assertEquals("Today", first.label)
        assertTrue(first.first)
        assertFalse((lines[3] as TabListItem.Header).first)
        assertEquals("Earlier", (lines[3] as TabListItem.Header).label)
        assertEquals("1 new chapter", (lines[1] as TabListItem.Update).chapters)
        assertEquals("3 new chapters", (lines[2] as TabListItem.Update).chapters)
        assertEquals(lines.size, lines.map { it.key }.toSet().size, "every line has a key of its own")
        assertTrue(lines.filterIsInstance<TabListItem.Header>().all { it.fullWidth })
        assertTrue(lines.filterIsInstance<TabListItem.Update>().none { it.fullWidth })
    }

    @Test
    fun `a feed that is not grouped by date is one list with no header and nothing to pin`() {
        val ungrouped = listOf(UpdatesGroup(null, listOf(TabsFixtures.libraryRow("a", 1), TabsFixtures.libraryRow("b", 3))))

        val lines = UpdatesRules.lines(ungrouped)

        assertEquals(2, lines.size)
        assertTrue(lines.all { it is TabListItem.Update })
        assertEquals(0, StickyTabHeaders.positions(lines).size)
        assertEquals(lines.size, lines.map { it.key }.toSet().size)
        assertEquals(emptyList(), UpdatesRules.lines(emptyList()))
    }

    @Test
    fun `the headers a grouped feed pins are the cells of its days`() {
        val grouped =
            listOf(
                UpdatesGroup(UpdatesDay.Today, listOf(TabsFixtures.libraryRow("a"), TabsFixtures.libraryRow("b"))),
                UpdatesGroup(UpdatesDay.Yesterday, listOf(TabsFixtures.libraryRow("c"))),
                UpdatesGroup(UpdatesDay.Earlier, listOf(TabsFixtures.libraryRow("d"))),
            )

        assertEquals(listOf(0, 3, 5), StickyTabHeaders.positions(UpdatesRules.lines(grouped)).toList())
    }

    @Test
    fun `the clear that is on offer with an Undo is said by the offer and not by a notice`() {
        val message = UserMessage(5, "Updates feed cleared.")

        assertNull(UpdatesRules.noticeOf(UpdatesUiState()))
        assertEquals("Updates feed cleared.", UpdatesRules.noticeOf(UpdatesUiState(message = message)))
        assertNull(UpdatesRules.noticeOf(UpdatesUiState(message = message, undo = UpdatesUndo(5))))
        assertEquals("Updates feed cleared.", UpdatesRules.noticeOf(UpdatesUiState(message = message, undo = UpdatesUndo(4))))
    }

    @Test
    fun `the day names are the ones of the Android app`() {
        assertEquals("Today", UpdatesRules.dayLabel(UpdatesDay.Today))
        assertEquals("Yesterday", UpdatesRules.dayLabel(UpdatesDay.Yesterday))
        assertEquals("This week", UpdatesRules.dayLabel(UpdatesDay.ThisWeek))
        assertEquals("Earlier", UpdatesRules.dayLabel(UpdatesDay.Earlier))
    }

    // Upcoming

    @Test
    fun `the upcoming subtitle counts what is shown`() {
        assertNull(UpcomingRules.subtitle(UpcomingUiState()))
        assertEquals("Nothing predicted", UpcomingRules.subtitle(UpcomingUiState(isLoaded = true)))
        assertEquals("1 title expected", UpcomingRules.subtitle(UpcomingUiState(isLoaded = true, shown = 1)))
        assertEquals("12 titles expected", UpcomingRules.subtitle(UpcomingUiState(isLoaded = true, shown = 12)))
    }

    @Test
    fun `an empty upcoming page says why, and offers the settings only when something is hidden`() {
        assertEquals(TabBody.Loading, UpcomingRules.bodyOf(UpcomingUiState()))
        assertEquals(TabBody.Empty, UpcomingRules.bodyOf(UpcomingUiState(isLoaded = true, empty = UpcomingEmpty.NothingPredicted)))
        assertEquals(TabBody.List, UpcomingRules.bodyOf(UpcomingUiState(isLoaded = true, shown = 2)))

        val nothing = UpcomingRules.emptyOf(UpcomingEmpty.NothingPredicted, hidden = 0)
        assertEquals("Nothing predicted yet", nothing.title)
        assertFalse(nothing.offersAdjust)
        val hidden = UpcomingRules.emptyOf(UpcomingEmpty.AllHidden, hidden = 4)
        assertEquals("Your settings hide everything", hidden.title)
        assertTrue(hidden.offersAdjust)
        val soon = UpcomingRules.emptyOf(UpcomingEmpty.NothingSoon, hidden = 1)
        assertEquals("Nothing is due soon", soon.title)
        assertTrue(soon.offersAdjust)
    }

    @Test
    fun `a day is Today, Tomorrow, or the weekday and the date`() {
        val today = UpcomingDay(epochDay = 20_000, weekday = 1, daysAway = 0, rows = emptyList())
        val tomorrow = UpcomingDay(epochDay = 20_001, weekday = 2, daysAway = 1, rows = emptyList())
        // 1 January 2026 is 20454 days after 1970 and a Thursday.
        val later = UpcomingDay(epochDay = 20_454, weekday = 4, daysAway = 5, rows = emptyList())

        assertEquals("Today", UpcomingRules.dayTitle(today, Locale.US))
        assertEquals("Tomorrow", UpcomingRules.dayTitle(tomorrow, Locale.US))
        assertEquals("Thu, Jan 1", UpcomingRules.dayTitle(later, Locale.US))
    }

    @Test
    fun `the rhythm line says how often, how far it can move and how much is unread`() {
        assertEquals("Every day", UpcomingRules.rhythm(TabsFixtures.prediction("a", interval = 1)))
        assertEquals("Every week", UpcomingRules.rhythm(TabsFixtures.prediction("a", interval = 7)))
        assertEquals("Every Thursday", UpcomingRules.rhythm(TabsFixtures.prediction("a", interval = 7, weekdays = 1 shl 3)))
        assertEquals("Every 2 weeks", UpcomingRules.rhythm(TabsFixtures.prediction("a", interval = 14)))
        assertEquals("Every other Friday", UpcomingRules.rhythm(TabsFixtures.prediction("a", interval = 14, weekdays = 1 shl 4)))
        assertEquals(
            "Every Saturday and Sunday",
            UpcomingRules.rhythm(
                TabsFixtures.prediction(
                    "a",
                    interval = 4,
                    weekdays =
                        (1 shl 5) or (1 shl 6),
                ),
            ),
        )
        assertEquals(
            "Every 3 days · 5 unread",
            UpcomingRules.rhythm(TabsFixtures.prediction("a", interval = 3, window = 2, unread = 5)),
        )
        assertEquals("On hiatus · 2 unread", UpcomingRules.rhythm(TabsFixtures.prediction("a", hiatus = true, unread = 2)))
    }

    @Test
    fun `the chip says late, today or in some days`() {
        assertEquals(DueChip("3d late", DueTone.Late), UpcomingRules.dueChip(TabsFixtures.prediction("a", daysAway = -3)))
        assertEquals(DueChip("Today", DueTone.Today), UpcomingRules.dueChip(TabsFixtures.prediction("a", daysAway = 0)))
        assertEquals(DueChip("in 4d", DueTone.Soon), UpcomingRules.dueChip(TabsFixtures.prediction("a", daysAway = 4)))
    }

    @Test
    fun `the bars fill by how sure the prediction is`() {
        assertEquals(3, UpcomingRules.filledBars(ReleaseConfidence.High))
        assertEquals(2, UpcomingRules.filledBars(ReleaseConfidence.Medium))
        assertEquals(1, UpcomingRules.filledBars(ReleaseConfidence.Low))
        assertEquals("Very reliable", UpcomingRules.confidenceLabel(ReleaseConfidence.High))
        assertEquals("Steady", UpcomingRules.confidenceLabel(ReleaseConfidence.Medium))
        assertEquals("A guess", UpcomingRules.confidenceLabel(ReleaseConfidence.Low))
    }

    @Test
    fun `the lines of the upcoming page are late, the days, stalled and the note, with keys of their own`() {
        val state =
            UpcomingUiState(
                isLoaded = true,
                late = listOf(TabsFixtures.prediction("late", daysAway = -2)),
                days =
                    listOf(
                        UpcomingDay(20_000, 1, 0, listOf(TabsFixtures.prediction("now", daysAway = 0))),
                        UpcomingDay(
                            20_001,
                            2,
                            1,
                            listOf(TabsFixtures.prediction("soon", daysAway = 1), TabsFixtures.prediction("soon2", daysAway = 1)),
                        ),
                    ),
                stalled = listOf(TabsFixtures.prediction("old", daysAway = -40)),
                shown = 5,
                hidden = 3,
            )

        val lines = UpcomingRules.lines(state, Locale.US)

        val headers = lines.filterIsInstance<TabListItem.Header>()
        assertEquals(listOf("Late", "Today", "Tomorrow", "Stalled"), headers.map { it.label })
        assertEquals(listOf(true, false, false, false), headers.map { it.first })
        assertEquals(5, lines.filterIsInstance<TabListItem.Prediction>().size)
        val note = lines.last() as TabListItem.HiddenNote
        assertEquals("3 titles are hidden by your settings", note.text)
        assertTrue(note.fullWidth)
        assertEquals(lines.size, lines.map { it.key }.toSet().size, "every line has a key of its own")
    }

    @Test
    fun `a page with nothing late and nothing stalled has only its days`() {
        val state =
            UpcomingUiState(isLoaded = true, days = listOf(UpcomingDay(20_000, 1, 0, listOf(TabsFixtures.prediction("a", 0)))), shown = 1)

        val lines = UpcomingRules.lines(state, Locale.US)

        assertEquals(2, lines.size)
        assertEquals("Today", (lines.first() as TabListItem.Header).label)
        assertTrue((lines.first() as TabListItem.Header).first)
    }

    @Test
    fun `every title of every section is found for the menu`() {
        val state =
            UpcomingUiState(
                late = listOf(TabsFixtures.prediction("a")),
                days = listOf(UpcomingDay(1, 1, 0, listOf(TabsFixtures.prediction("b"), TabsFixtures.prediction("c")))),
                stalled = listOf(TabsFixtures.prediction("d")),
            )

        assertEquals(listOf("a", "b", "c", "d"), UpcomingRules.rowsOf(state).map { it.series.mangaId })
    }

    // Upcoming settings

    @Test
    fun `the shelves and sources rows say how many are listed`() {
        val none = UpcomingSettingsUiState(isLoaded = true)
        assertEquals("All listed", UpcomingSettingsRules.shelvesValue(none))
        assertEquals("All listed", UpcomingSettingsRules.sourcesValue(none))

        val some =
            UpcomingSettingsUiState(
                isLoaded = true,
                shelves = listOf(UpcomingShelfRow("s1", "Weekly", 3, skipped = true), UpcomingShelfRow("s2", "Bulk", 1, skipped = false)),
                sources = listOf(UpcomingSourceRow("a", "Alpha", 4, skipped = false), UpcomingSourceRow("b", "Beta", 1, skipped = true)),
            )
        // The titles on no shelf count as one more shelf, listed by default.
        assertEquals("2 of 3 listed", UpcomingSettingsRules.shelvesValue(some))
        assertEquals("1 of 2 listed", UpcomingSettingsRules.sourcesValue(some))
    }

    @Test
    fun `the captions of the switches follow their state`() {
        assertEquals("Every estimate, guesses included", UpcomingSettingsRules.qualityCaption(ReleaseConfidence.Low))
        assertEquals("Titles with a regular rhythm", UpcomingSettingsRules.qualityCaption(ReleaseConfidence.Medium))
        assertEquals("Only titles that never miss", UpcomingSettingsRules.qualityCaption(ReleaseConfidence.High))
        assertEquals("Off", UpcomingSettingsRules.backlogLabel(0))
        assertEquals("20", UpcomingSettingsRules.backlogLabel(20))
        assertEquals("Titles are listed however much is unread", UpcomingSettingsRules.backlogCaption(0))
        assertEquals("Titles with more than 20 unread chapters are left out", UpcomingSettingsRules.backlogCaption(20))
        assertEquals("Titles past their day are listed as Late", UpcomingSettingsRules.lateCaption(true))
        assertEquals("Titles past their day are left out", UpcomingSettingsRules.lateCaption(false))
        assertEquals("Only the titles you pinned are listed", UpcomingSettingsRules.pinnedCaption(true))
        assertEquals("Titles you never opened are listed too", UpcomingSettingsRules.startedCaption(false))
        assertEquals("Titles far past their rhythm or on hiatus are left out", UpcomingSettingsRules.stalledCaption(false))
    }

    // Stats

    @Test
    fun `a page with no history is empty, and a period with nothing in it is not`() {
        assertTrue(StatsRules.isEmpty(StatsUiState(isLoaded = true)))
        assertFalse(StatsRules.isEmpty(StatsUiState(isLoaded = true, hasHistory = true)), "the pickers stay for another period")
        assertFalse(StatsRules.isEmpty(StatsUiState(isLoaded = true, hasHistory = true, chaptersRead = 1)))
    }

    @Test
    fun `the pickers say the period and the type in the words of the Android app`() {
        assertEquals(
            listOf("Week", "Month", "3 Months", "All Time"),
            StatisticsPeriod.entries.map { StatsRules.periodLabel(it) },
        )
        assertEquals(listOf("All", "Comics", "Novels"), LibraryContentType.entries.map { StatsRules.kindLabel(it) })
    }

    @Test
    fun `an hour is written the way the clock of the PC is`() {
        assertEquals("12 AM", StatsRules.hourLabel(0, Locale.US))
        assertEquals("9 AM", StatsRules.hourLabel(9, Locale.US))
        assertEquals("12 PM", StatsRules.hourLabel(12, Locale.US))
        assertEquals("9 PM", StatsRules.hourLabel(21, Locale.US))
        assertEquals("21:00", StatsRules.hourLabel(21, Locale.GERMANY))
        assertEquals("00:00", StatsRules.hourLabel(0, Locale.GERMANY))
        assertEquals("11 PM", StatsRules.hourLabel(99, Locale.US), "an hour out of range is the last hour")
        assertEquals(listOf(0, 6, 12, 18), StatsRules.AXIS_HOURS)
    }

    @Test
    fun `the bars of the hours share the height of the busiest hour`() {
        val hours =
            List(24) {
                if (it == 21) {
                    4_000L
                } else if (it == 9) {
                    1_000L
                } else {
                    0L
                }
            }

        val shares = StatsRules.hourShares(hours)

        assertEquals(24, shares.size)
        assertEquals(1f, shares[21])
        assertEquals(0.25f, shares[9])
        assertEquals(0f, shares[0])
        assertEquals(List(24) { 0f }, StatsRules.hourShares(List(24) { 0L }), "an empty day has no bar and no division by zero")
        assertEquals(emptyList(), StatsRules.hourShares(emptyList()))
    }

    @Test
    fun `the pointer over an hour reads the hour and the time read in it`() {
        assertEquals("9 PM: 1h 20m", StatsRules.hourCaption(21, 80 * 60_000L, Locale.US))
        assertEquals("12 AM: 0m", StatsRules.hourCaption(0, 0L, Locale.US))
        // 24 bars: the bar under x is found the way the week chart finds its bar.
        assertEquals(0, StatsRules.barAt(1f, 240f, 24))
        assertEquals(12, StatsRules.barAt(125f, 240f, 24))
        assertEquals(23, StatsRules.barAt(240f, 240f, 24))
        assertEquals(-1, StatsRules.barAt(241f, 240f, 24))
    }

    @Test
    fun `the split bar is the share of comics, and shows only when something was read`() {
        assertFalse(StatsRules.showsSplit(StatsUiState()))
        assertTrue(StatsRules.showsSplit(StatsUiState(novelsMs = 1)))
        assertEquals(0.75f, StatsRules.comicsShare(StatsUiState(comicsMs = 3_000, novelsMs = 1_000)))
        assertEquals(0f, StatsRules.comicsShare(StatsUiState()))
        assertEquals(1f, StatsRules.comicsShare(StatsUiState(comicsMs = 9_000)))
    }

    @Test
    fun `time reads as the Android app writes it`() {
        assertEquals("0m", StatsRules.duration(0))
        assertEquals("45m", StatsRules.duration(45 * 60_000L))
        assertEquals("5h 20m", StatsRules.duration((5 * 60 + 20) * 60_000L))
    }

    @Test
    fun `the busiest day is named in full, or a dash when nothing was read`() {
        assertEquals("Friday", StatsRules.busiest(5, Locale.US))
        assertEquals("-", StatsRules.busiest(null, Locale.US))
    }

    @Test
    fun `the bars are shares of the busiest day and the letters name the weekdays`() {
        assertEquals(listOf(0f, 0.5f, 1f), StatsRules.barShares(TabsFixtures.days()))
        assertEquals(listOf("T", "W", "T"), StatsRules.barLetters(TabsFixtures.days(), Locale.US))
        assertEquals(listOf(0f), StatsRules.barShares(listOf(DayReading(1, 1, 0, false))))
        assertEquals(emptyList(), StatsRules.barShares(emptyList()))
    }

    @Test
    fun `the pointer finds the bar under it`() {
        assertEquals(0, StatsRules.barAt(0f, 140f, 14))
        assertEquals(0, StatsRules.barAt(9.9f, 140f, 14))
        assertEquals(1, StatsRules.barAt(10f, 140f, 14))
        assertEquals(13, StatsRules.barAt(140f, 140f, 14))
        assertEquals(-1, StatsRules.barAt(-1f, 140f, 14))
        assertEquals(-1, StatsRules.barAt(141f, 140f, 14))
        assertEquals(-1, StatsRules.barAt(5f, 0f, 14))
        assertEquals(-1, StatsRules.barAt(5f, 140f, 0))
    }

    @Test
    fun `a bar reads as the day and the time on it`() {
        val list = TabsFixtures.days()
        assertEquals("Today: 1h", StatsRules.barCaption(list[2], Locale.US))
        assertEquals("Wed, Dec 31: 30m", StatsRules.barCaption(list[1], Locale.US))
        assertEquals("Tue, Dec 30: 0m", StatsRules.barCaption(list[0], Locale.US))
    }

    // Links and text

    @Test
    fun `a link to one of these pages opens it, and any other page is another area's`() {
        assertEquals(Route.Updates, TabLinks.routeOf(LinkPage.RecentUpdates))
        assertEquals(Route.Upcoming, TabLinks.routeOf(LinkPage.Upcoming))
        assertEquals(Route.Stats, TabLinks.routeOf(LinkPage.Statistics))
        assertNull(TabLinks.routeOf(LinkPage.Downloads))
    }

    @Test
    fun `a cover address needs a url and keeps the source and headers`() {
        assertNull(coverRef(null, "alpha", null))
        assertNull(coverRef("  ", "alpha", null))
        val ref = coverRef("https://x/y.png", "alpha", mapOf("Referer" to "r"))
        assertEquals("https://x/y.png", ref?.url)
        assertEquals("alpha", ref?.sourceId)
        assertEquals(mapOf("Referer" to "r"), ref?.headers)
    }

    @Test
    fun `the plural forms agree with the count`() {
        assertEquals("1 day", TabsText.days(1))
        assertEquals("0 days", TabsText.days(0))
        assertEquals("1 title", TabsText.hiddenCount(1))
        assertEquals("2 titles", TabsText.hiddenCount(2))
        assertEquals("1 title is hidden by your settings", TabsText.hiddenNote(1))
        assertEquals("Chapter Zero will not be predicted", TabsText.hiddenMessage("Chapter Zero"))
        assertEquals("30d", TabsText.horizon(30))
        assertEquals("Titles expected within 14 days", TabsText.horizonCaption(14))
    }
}
