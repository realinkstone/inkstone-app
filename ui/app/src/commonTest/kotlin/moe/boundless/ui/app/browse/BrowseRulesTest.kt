package moe.boundless.ui.app.browse

import androidx.compose.ui.unit.dp
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.model.MangaStatus
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.feature.browse.PagingState
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TagFilterState
import moe.boundless.feature.browse.TagStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowseRulesTest {
    @Test
    fun `the page waits until the installed list was read`() {
        assertEquals(BrowseHomeBody.Loading, browseHomeBody(homeState("a", loaded = false)))
    }

    @Test
    fun `a fresh install opens on the Boundless page`() {
        assertEquals(BrowseHomeBody.Info, browseHomeBody(homeState()))
    }

    @Test
    fun `a chosen source shows its page`() {
        val state = homeState("a", "b", selected = BrowsePill.Source("b"))
        assertEquals(BrowseHomeBody.Source("b"), browseHomeBody(state))
        assertEquals("b", state.shownSourceId())
        assertFalse(state.showsAllSources())
    }

    @Test
    fun `a chosen source that went away falls back to the Boundless page`() {
        val state = homeState("a", selected = BrowsePill.Source("gone"))
        assertEquals(BrowseHomeBody.Info, browseHomeBody(state))
        assertNull(state.shownSourceId())
    }

    @Test
    fun `All Sources shows only while it is offered`() {
        assertEquals(BrowseHomeBody.All, browseHomeBody(homeState("a", selected = BrowsePill.All, all = true)))
        assertTrue(homeState("a", selected = BrowsePill.All, all = true).showsAllSources())
        assertEquals(BrowseHomeBody.Info, browseHomeBody(homeState("a", selected = BrowsePill.All, all = false)))
    }

    @Test
    fun `the tabs run Boundless then All Sources then each source`() {
        assertEquals(
            listOf(BrowsePill.Info, BrowsePill.All, BrowsePill.Source("a"), BrowsePill.Source("b")),
            BrowseTabs.of(homeState("a", "b", all = true)),
        )
        assertEquals(listOf(BrowsePill.Info, BrowsePill.Source("a")), BrowseTabs.of(homeState("a")))
    }

    @Test
    fun `a tab keeps its scroll under a key that follows the page`() {
        assertEquals("boundless", BrowseTabs.key(BrowsePill.Info))
        assertEquals("all", BrowseTabs.key(BrowsePill.All))
        assertEquals("source:a", BrowseTabs.key(BrowsePill.Source("a")))
    }

    @Test
    fun `paging steps to the next tab and stops at the ends`() {
        val tabs = BrowseTabs.of(homeState("a", "b", all = true))
        assertEquals(BrowsePill.All, BrowseTabs.step(tabs, BrowsePill.Info, 1))
        assertEquals(BrowsePill.Source("b"), BrowseTabs.step(tabs, BrowsePill.Source("a"), 1))
        assertEquals(BrowsePill.Source("b"), BrowseTabs.step(tabs, BrowsePill.Source("b"), 1))
        assertEquals(BrowsePill.Info, BrowseTabs.step(tabs, BrowsePill.Info, -1))
        assertEquals(BrowsePill.Source("a"), BrowseTabs.step(tabs, BrowsePill.Source("b"), -1))
    }

    @Test
    fun `a tab that is gone steps from the Boundless page`() {
        val tabs = BrowseTabs.of(homeState("a"))
        assertEquals(BrowsePill.Source("a"), BrowseTabs.step(tabs, BrowsePill.Source("gone"), 1))
    }

    @Test
    fun `the key that pages tabs says nothing at an end`() {
        assertNull(homeState("a", selected = BrowsePill.Info).tabAfter(-1))
        assertEquals(BrowsePill.Source("a"), homeState("a", selected = BrowsePill.Info).tabAfter(1))
        assertNull(homeState("a", selected = BrowsePill.Source("a")).tabAfter(1))
    }

    private fun source(
        availability: BrowseAvailability = BrowseAvailability.Ready,
        items: List<moe.boundless.feature.browse.TitleCard> = emptyList(),
        paging: PagingState = PagingState(),
        error: moe.boundless.core.common.ScreenError? = null,
        reason: EmptyReason? = null,
    ) = SourceBrowseUiState(availability = availability, items = items, paging = paging, error = error, emptyReason = reason)

    @Test
    fun `a source that is still being read shows the wait`() {
        assertEquals(SourceBrowseBody.Loading, sourceBrowseBody(source(BrowseAvailability.Loading)))
    }

    @Test
    fun `a source that cannot be browsed says why and sends nothing`() {
        for (availability in listOf(BrowseAvailability.NotInstalled, BrowseAvailability.Disabled, BrowseAvailability.Locked)) {
            assertEquals(SourceBrowseBody.Unavailable(availability), sourceBrowseBody(source(availability, items = listOf(titleCard()))))
        }
    }

    @Test
    fun `titles show as a grid with no footer at the end of a feed`() {
        assertEquals(SourceBrowseBody.Grid(GridFooter.None), sourceBrowseBody(source(items = listOf(titleCard()))))
    }

    @Test
    fun `a page in flight puts a loading footer under the titles`() {
        val body = sourceBrowseBody(source(items = listOf(titleCard()), paging = PagingState(isLoading = true)))
        assertEquals(SourceBrowseBody.Grid(GridFooter.Loading), body)
    }

    @Test
    fun `a failed next page keeps the titles and offers retry under them`() {
        val error = failure()
        assertEquals(SourceBrowseBody.Grid(GridFooter.Failed(error)), sourceBrowseBody(source(items = listOf(titleCard()), error = error)))
    }

    @Test
    fun `a failed first page fills the page with the error`() {
        val error = failure()
        assertEquals(SourceBrowseBody.Failed(error), sourceBrowseBody(source(error = error)))
    }

    @Test
    fun `nothing to show says why once no page is in flight`() {
        assertEquals(SourceBrowseBody.Empty(EmptyReason.NoResults), sourceBrowseBody(source(reason = EmptyReason.NoResults)))
        assertEquals(
            SourceBrowseBody.Loading,
            sourceBrowseBody(source(reason = EmptyReason.NoResults, paging = PagingState(isLoading = true))),
        )
    }

    @Test
    fun `a first page on its way shows the wait`() {
        assertEquals(SourceBrowseBody.Loading, sourceBrowseBody(source()))
    }

    @Test
    fun `the genre sheet follows the state of the filter`() {
        assertEquals(TagSheetBody.Loading, tagSheetBody(TagFilterState(TagStatus.NotLoaded)))
        assertEquals(TagSheetBody.Loading, tagSheetBody(TagFilterState(TagStatus.Loading)))
        assertEquals(TagSheetBody.Choices(firstOnlyNote = false), tagSheetBody(TagFilterState(TagStatus.Ready, selectedIds = listOf("a"))))
        assertEquals(
            TagSheetBody.Choices(firstOnlyNote = true),
            tagSheetBody(TagFilterState(TagStatus.Ready, selectedIds = listOf("a", "b"))),
        )
        assertEquals(TagSheetBody.NoFilters, tagSheetBody(TagFilterState(TagStatus.Unavailable)))
        assertEquals(TagSheetBody.Failed, tagSheetBody(TagFilterState(TagStatus.Failed)))
    }

    @Test
    fun `typing the search that is already in force changes nothing`() {
        assertNull(searchEventFor("naruto", current = "naruto"))
        assertNull(searchEventFor("  naruto ", current = "naruto"))
        assertNull(searchEventFor("   ", current = ""))
    }

    @Test
    fun `a new search is sent trimmed and an emptied one clears`() {
        assertEquals(SourceBrowseEvent.Search("one piece"), searchEventFor("  one piece ", current = ""))
        assertEquals(SourceBrowseEvent.Search(""), searchEventFor("", current = "naruto"))
    }

    @Test
    fun `a film wears no Completed badge but a finished series does`() {
        assertEquals(MangaStatus.Unknown, coverStatus(MangaStatus.Completed, episodes = 1))
        assertEquals(MangaStatus.Completed, coverStatus(MangaStatus.Completed, episodes = 12))
        assertEquals(MangaStatus.Completed, coverStatus(MangaStatus.Completed, episodes = null))
        assertEquals(MangaStatus.Ongoing, coverStatus(MangaStatus.Ongoing, episodes = 1))
    }

    @Test
    fun `a count of nothing is not shown`() {
        assertEquals(12, titleCard(chapters = 12).shownCount())
        assertNull(titleCard(chapters = 0).shownCount())
        assertNull(titleCard(chapters = 1).shownCount())
        assertNull(titleCard(chapters = null).shownCount())
    }

    @Test
    fun `a hidden cover is shown before it is opened`() {
        assertEquals(SourceBrowseEvent.RevealCover("m1"), titleCard(blurred = true).tapEvent())
        assertEquals(SourceBrowseEvent.OpenTitle("m1"), titleCard(blurred = false).tapEvent())
    }

    @Test
    fun `the page opens with the hero while the lead is a spotlight with covers or on its way`() {
        val ready = SectionPhase.Ready(listOf(titleCard()))
        assertTrue(listOf(feedSection("a", ready, RailModule.Spotlight)).leadsWithHero())
        assertTrue(listOf(feedSection("a", SectionPhase.Loading, RailModule.Spotlight)).leadsWithHero())
        assertFalse(listOf(feedSection("a", SectionPhase.Empty, RailModule.Spotlight)).leadsWithHero())
        assertFalse(listOf(feedSection("a", SectionPhase.Failed(failure()), RailModule.Spotlight)).leadsWithHero())
        assertFalse(listOf(feedSection("a", SectionPhase.Ready(emptyList()), RailModule.Spotlight)).leadsWithHero())
        assertFalse(listOf(feedSection("a", ready, RailModule.Ledger)).leadsWithHero())
        assertFalse(emptyList<moe.boundless.feature.browse.FeedSection>().leadsWithHero())
    }

    @Test
    fun `a security check is the one failure that has its own card`() {
        val check = failure(kind = ErrorKind.Challenge, origin = "https://site.test")
        assertEquals(check, feedSection("a", SectionPhase.Failed(check)).securityCheck())
        assertNull(feedSection("a", SectionPhase.Failed(failure(kind = ErrorKind.Challenge))).securityCheck())
        assertNull(feedSection("a", SectionPhase.Failed(failure())).securityCheck())
        assertNull(feedSection("a", SectionPhase.Loading).securityCheck())
    }

    @Test
    fun `numerals belong to a ranking and not to a feed in time order`() {
        for (name in listOf(
            "Popular",
            "Trending now",
            "Top Rated",
            "Most Viewed",
            "Best of 2024",
        )) {
            assertTrue(RankedFeeds.isRanking(name), name)
        }
        for (name in listOf("Latest Updates", "New Releases", "Recently Added")) assertFalse(RankedFeeds.isRanking(name), name)
    }

    @Test
    fun `a rail of reader covers stays in posters`() {
        assertFalse(BrowseRecipes.isLandscape(listOf(titleCard(), titleCard(), titleCard())))
        assertFalse(BrowseRecipes.isLandscape(emptyList()))
    }

    @Test
    fun `a poster of a rail keeps to its range and shows a peek of the next`() {
        for (width in listOf(320f, 411f, 600f, 840f, 1100f, 1600f)) {
            val poster = BrowseRecipes.posterWidthDp(width)
            assertTrue(poster in BrowseRecipes.POSTER_MIN_DP..BrowseRecipes.POSTER_MAX_DP, "$width gave $poster")
        }
    }

    @Test
    fun `a rail starts at the gutter at every width`() {
        assertEquals(18.dp, RailGeometry(411f).side)
        assertEquals(18.dp, RailGeometry(BrowseRecipes.CONTENT_MAX_DP + 500f).side)
    }

    @Test
    fun `ranked posters count on from the hero`() {
        assertEquals(BrowseRecipes.HERO_COUNT + 1, BrowseRecipes.rankOf(0))
        assertEquals(BrowseRecipes.HERO_COUNT + 4, BrowseRecipes.rankOf(3))
        assertEquals(1, BrowseRecipes.rankOf(0, first = 1))
    }

    @Test
    fun `the numeral is half as tall as the poster beside it`() {
        assertEquals(BrowseRecipes.POSTER_ASPECT * 100f * BrowseRecipes.RANK_HEIGHT_FRACTION, BrowseRecipes.numeralSizeDp(100f))
    }

    @Test
    fun `a ledger column keeps to its range`() {
        for (width in listOf(320f, 411f, 840f, 1100f, 1600f)) {
            val column = BrowseRecipes.ledgerColumnDp(width)
            assertTrue(column in 240f..BrowseRecipes.LEDGER_COLUMN_MAX_DP, "$width gave $column")
        }
    }

    @Test
    fun `the bar says the title once the headline has gone`() {
        assertFalse(BarRules.titleShown(index = 0, offset = 10, gonePx = 64f))
        assertTrue(BarRules.titleShown(index = 0, offset = 65, gonePx = 64f))
        assertTrue(BarRules.titleShown(index = 1, offset = 0, gonePx = 64f))
    }

    @Test
    fun `the tabs are pinned once they scroll off the top`() {
        assertFalse(BarRules.tabsPinned(index = 0, offset = 100, tabsTopPx = 120f))
        assertTrue(BarRules.tabsPinned(index = 0, offset = 120, tabsTopPx = 120f))
        assertTrue(BarRules.tabsPinned(index = 2, offset = 0, tabsTopPx = 120f))
    }
}
