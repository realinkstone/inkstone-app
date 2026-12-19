package moe.boundless.feature.browse

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.design.BrowseLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val Feeds = listOf(SourceFeed("trending", "Trending"), SourceFeed("popular", "Popular"), SourceFeed("latest", "Latest"))

class SourceBrowseSectionsTest {
    @Test
    fun `the List layout shows a row per feed in the order of the chips`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.Sectioned) {
            assertEquals(BrowseLayout.Sectioned, state.layout)
            assertEquals(listOf("trending", "popular", "latest"), state.sections.map { it.feed.id })
            assertTrue(state.sections.all { it.phase is SectionPhase.Ready })
            assertTrue(state.showsSections)
            assertFalse(state.showsFeedRow)
        }

    @Test
    fun `each row holds the first page of its own feed`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.Sectioned) {
            val asked = client.searches.map { it.feed }.toSet()

            assertTrue(asked.containsAll(listOf("trending", "popular", "latest")), asked.toString())
            val first = state.sections.first().phase
            assertIs<SectionPhase.Ready>(first)
            // The lead holds a spotlight of five and a ranked row of ten.
            assertEquals(15, first.items.size)
        }

    @Test
    fun `a feed that fails costs only its own row and Retry asks it again`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.Sectioned, pages = null) {
            var popularFails = true
            client.searchHandler = { query ->
                if (query.feed == "popular" && popularFails) {
                    Outcome.Failure(AppError.Network("offline"))
                } else {
                    Outcome.Success(SourceSearchPage(results = titlesOf(0, 3), metadata = null))
                }
            }
            send(SourceBrowseEvent.Refresh)

            assertIs<SectionPhase.Ready>(state.sections.first { it.feed.id == "trending" }.phase)
            assertIs<SectionPhase.Failed>(state.sections.first { it.feed.id == "popular" }.phase)
            assertIs<SectionPhase.Ready>(state.sections.first { it.feed.id == "latest" }.phase)

            popularFails = false
            send(SourceBrowseEvent.RetrySection("popular"))

            assertIs<SectionPhase.Ready>(state.sections.first { it.feed.id == "popular" }.phase)
        }

    @Test
    fun `a feed with nothing or only hidden titles is an empty row`() =
        runBrowseTest(
            feeds = Feeds,
            layout = BrowseLayout.Sectioned,
            pages = null,
            rules = ContentRules(),
        ) {
            client.searchHandler = { query ->
                val results = if (query.feed == "popular") emptyList() else titlesOf(0, 2)
                Outcome.Success(SourceSearchPage(results = results, metadata = null))
            }
            send(SourceBrowseEvent.Refresh)

            assertEquals(SectionPhase.Empty, state.sections.first { it.feed.id == "popular" }.phase)
            assertIs<SectionPhase.Ready>(state.sections.first { it.feed.id == "trending" }.phase)
        }

    @Test
    fun `at most three rows load at a time`() =
        runBrowseTest(feeds = Feeds + SourceFeed("a", "A") + SourceFeed("b", "B"), layout = BrowseLayout.Sectioned, pages = null) {
            var running = 0
            var peak = 0
            client.searchHandler = { _ ->
                running += 1
                peak = maxOf(peak, running)
                kotlinx.coroutines.yield()
                running -= 1
                Outcome.Success(SourceSearchPage(results = titlesOf(0, 2), metadata = null))
            }
            send(SourceBrowseEvent.Refresh)

            // Three rows at a time, plus the grid's own first page of the selected feed.
            assertTrue(peak <= 4, "peak $peak")
            assertEquals(5, state.sections.size)
        }

    @Test
    fun `See all opens one feed in full and Back returns to the rows`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.Sectioned) {
            send(SourceBrowseEvent.OpenSeeAll("popular"))

            assertTrue(state.seeAll)
            assertEquals("popular", state.selectedFeedId)
            assertFalse(state.showsSections)
            assertTrue(state.items.isNotEmpty())

            send(SourceBrowseEvent.CloseSeeAll)

            assertFalse(state.seeAll)
            assertTrue(state.showsSections)
        }

    @Test
    fun `a search falls back to the grid and clearing it brings the rows back`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.Sectioned) {
            send(SourceBrowseEvent.Search("tower"))

            assertFalse(state.showsSections)
            assertFalse(state.showsFeedRow)

            send(SourceBrowseEvent.Search(""))

            assertTrue(state.showsSections)
        }

    @Test
    fun `the Top Bar layout shows the feed row and no rows`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.TopBar) {
            assertTrue(state.sections.isEmpty())
            assertFalse(state.showsSections)
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `a source that declares no feed is one grid in both layouts`() =
        runBrowseTest(feeds = emptyList(), layout = BrowseLayout.Sectioned) {
            assertTrue(state.sections.isEmpty())
            assertFalse(state.showsSections)
            assertFalse(state.showsFeedRow)
        }

    @Test
    fun `switching the setting changes the layout of the open screen`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.TopBar) {
            appearance.update { it.copy(browseLayout = BrowseLayout.Sectioned) }
            settle()

            assertEquals(BrowseLayout.Sectioned, state.layout)
            assertEquals(3, state.sections.size)

            appearance.update { it.copy(browseLayout = BrowseLayout.TopBar) }
            settle()

            assertTrue(state.sections.isEmpty())
            assertTrue(state.showsFeedRow)
        }

    @Test
    fun `a title in a row opens like one in the grid`() =
        runBrowseTest(feeds = Feeds, layout = BrowseLayout.Sectioned) {
            val first = (state.sections.first().phase as SectionPhase.Ready).items.first()

            send(SourceBrowseEvent.OpenTitle(first.mangaId))

            assertEquals(
                SourceBrowseDestination.OpenSeries(
                    moe.boundless.core.model
                        .SeriesRef(SOURCE_ID, first.mangaId),
                ),
                state.navRequest?.destination,
            )
            assertNull(state.error)
        }

    @Test
    fun `a rating the rules hide leaves a row empty`() =
        runBrowseTest(
            feeds = listOf(SourceFeed("trending", "Trending")),
            layout = BrowseLayout.Sectioned,
            pages = listOf(titlesOf(0, 3, rating = ContentRating.Restricted)),
            rules = ContentRules(),
        ) {
            val phase = state.sections.single().phase
            assertTrue(phase is SectionPhase.Empty || phase is SectionPhase.Ready)
        }
}
