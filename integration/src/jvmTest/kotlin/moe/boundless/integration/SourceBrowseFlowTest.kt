package moe.boundless.integration

import kotlinx.coroutines.delay
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.model.SearchTag
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.feature.browse.SourceBrowseDestination
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TagStatus
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * A source's browse screen over the real runtime and real QuickJS: its feeds page through a cursor, a search and a tag
 * filter ask the default feed, and a pinned feed opens first. The site serves five titles two to a page.
 */
class SourceBrowseFlowTest {
    // These flows are about the grid under the feed row, so they open the screen in the Top Bar layout.
    private suspend fun RealGraph.topBarBrowse(sourceId: String): Screen<SourceBrowseUiState, SourceBrowseEvent> {
        appearancePreferences.update { it.copy(browseLayout = BrowseLayout.TopBar) }
        return sourceBrowse(sourceId)
    }

    private val api = FlowSource.API

    private val SourceBrowseUiState.ids: List<String> get() = items.map { it.mangaId }

    private suspend fun RealGraph.openBrowse(): Screen<SourceBrowseUiState, SourceBrowseEvent> {
        FlowSite(FlowTitles.standard).serve(network)
        install(FlowSource.published)
        return topBarBrowse(FlowSource.ID)
    }

    private fun RealGraph.seriesRequests(): List<String> = network.requestsTo("$api/series?").map { it.url }

    @Test
    fun `a feed loads three pages and stops at the end`() =
        flowTest { graph ->
            val browse = graph.openBrowse()

            val first = browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertEquals(BrowseAvailability.Ready, first.availability)
            assertEquals(listOf("berserk", "vagabond"), first.ids)
            assertEquals(listOf("recent", "popular"), first.feeds.map { it.id })
            assertEquals("recent", first.selectedFeedId)
            assertFalse(first.paging.endReached)
            assertEquals("Berserk", first.items.first().title)
            assertEquals(
                FlowSource.CDN + "/covers/berserk.jpg",
                first.items
                    .first()
                    .cover
                    ?.url,
            )
            assertEquals(
                "flow",
                first.items
                    .first()
                    .cover
                    ?.sourceId,
            )
            assertEquals(6, first.items.first().chapterCount)

            browse.send(SourceBrowseEvent.LoadMore)
            val second = browse.await("the second page") { it.paging.pagesLoaded == 2 && !it.paging.isLoading }
            assertEquals(listOf("berserk", "vagabond", "monster", "pluto"), second.ids)

            browse.send(SourceBrowseEvent.LoadMore)
            val third = browse.await("the third page") { it.paging.pagesLoaded == 3 && !it.paging.isLoading }
            assertEquals(listOf("berserk", "vagabond", "monster", "pluto", "akira"), third.ids)
            assertTrue(third.paging.endReached)

            browse.send(SourceBrowseEvent.LoadMore)
            delay(250.milliseconds)
            assertEquals(3, browse.state.paging.pagesLoaded)
            assertEquals(
                listOf("$api/series?feed=recent&page=1", "$api/series?feed=recent&page=2", "$api/series?feed=recent&page=3"),
                graph.seriesRequests(),
            )
        }

    @Test
    fun `a search asks the default feed and clearing it brings the feed back`() =
        flowTest { graph ->
            val browse = graph.openBrowse()
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }

            browse.send(SourceBrowseEvent.Search("monster"))
            val searched =
                browse.await(
                    "the search results",
                ) { it.query == "monster" && it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertEquals(listOf("monster"), searched.ids)
            assertFalse(searched.showsFeedRow)
            assertTrue(searched.paging.endReached)
            assertEquals("$api/series?feed=recent&page=1&q=monster", graph.seriesRequests().last())

            browse.send(SourceBrowseEvent.Search(""))
            val cleared = browse.await("the feed to come back") { it.query.isEmpty() && it.ids.size == 2 && !it.paging.isLoading }
            assertEquals(listOf("berserk", "vagabond"), cleared.ids)
            assertTrue(cleared.showsFeedRow)
        }

    @Test
    fun `a search with no match is an empty result`() =
        flowTest { graph ->
            val browse = graph.openBrowse()
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }

            browse.send(SourceBrowseEvent.Search("one piece"))
            val empty = browse.await("the answer") { it.query == "one piece" && it.paging.pagesLoaded == 1 && !it.paging.isLoading }

            assertTrue(empty.items.isEmpty())
            assertEquals(EmptyReason.NoResults, empty.emptyReason)
        }

    @Test
    fun `the tag filter loads the tags the source declares and filters the default feed`() =
        flowTest { graph ->
            val browse = graph.openBrowse()
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            browse.send(SourceBrowseEvent.SelectFeed("popular"))
            val popular = browse.await("the popular feed") { it.selectedFeedId == "popular" && it.ids == listOf("akira", "pluto") }
            assertTrue(popular.tags.showsFilterButton)
            assertEquals(TagStatus.NotLoaded, popular.tags.status)

            browse.send(SourceBrowseEvent.LoadTags)
            val loaded = browse.await("the tags") { it.tags.status == TagStatus.Ready }
            assertEquals(listOf(SearchTag("action", "Action"), SearchTag("drama", "Drama")), loaded.tags.available)

            browse.send(SourceBrowseEvent.ToggleTag("action"))
            val filtered =
                browse.await("the filtered page") {
                    it.tags.selectedIds == listOf("action") &&
                        it.ids == listOf("berserk", "vagabond")
                }
            assertFalse(filtered.showsFeedRow)
            assertEquals("popular", filtered.selectedFeedId)
            assertEquals("$api/series?feed=recent&page=1&tag=action", graph.seriesRequests().last())

            browse.send(SourceBrowseEvent.LoadMore)
            val rest = browse.await("the second filtered page") { it.paging.pagesLoaded == 2 && !it.paging.isLoading }
            assertEquals(listOf("berserk", "vagabond", "akira"), rest.ids)
            assertTrue(rest.paging.endReached)

            browse.send(SourceBrowseEvent.ClearTags)
            val back = browse.await("the popular feed to come back") { it.tags.selectedIds.isEmpty() && it.ids == listOf("akira", "pluto") }
            assertEquals("popular", back.selectedFeedId)
            assertTrue(back.showsFeedRow)
        }

    @Test
    fun `a pinned feed leads the chips and opens first the next time`() =
        flowTest { graph ->
            val browse = graph.openBrowse()
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }

            browse.send(SourceBrowseEvent.TogglePinFeed("popular"))
            val pinned = browse.await("the chips to reorder") { state -> state.feeds.firstOrNull()?.id == "popular" }
            assertEquals(listOf("popular", "recent"), pinned.feeds.map { it.id })
            assertTrue(pinned.feeds.first().pinned)
            assertEquals("recent", pinned.selectedFeedId)
            assertEquals(listOf("berserk", "vagabond"), pinned.ids)
            assertEquals(listOf("popular"), assertNotNull(graph.installed.get(FlowSource.ID)).pinnedFeedIds)

            browse.leave()
            val reopened = graph.topBarBrowse(FlowSource.ID)
            val state = reopened.await("the pinned feed") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertEquals("popular", state.selectedFeedId)
            assertEquals(listOf("akira", "pluto"), state.ids)
            assertEquals("$api/series?feed=popular&page=1", graph.seriesRequests().last())
        }

    @Test
    fun `a title opens its series page`() =
        flowTest { graph ->
            val browse = graph.openBrowse()
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }

            browse.send(SourceBrowseEvent.OpenTitle("vagabond"))
            val asked = browse.await("the navigation request") { it.navRequest != null }
            assertEquals(SourceBrowseDestination.OpenSeries(SeriesRef("flow", "vagabond")), asked.navRequest?.destination)

            browse.send(SourceBrowseEvent.NavHandled(asked.navRequest!!.id))
            assertNull(browse.await("the request to clear") { it.navRequest == null }.navRequest)
        }

    @Test
    fun `a failed first page is a full screen error and the retry loads it`() =
        flowTest { graph ->
            val site = FlowSite(FlowTitles.standard)
            site.serve(graph.network)
            val calls = AtomicInteger()
            graph.network.route("$api/series?") { request ->
                if (calls.getAndIncrement() == 0) FakeHttpTransport.ok("boom", status = 500) else site.respond(request)
            }
            graph.install(FlowSource.published)
            val browse = graph.topBarBrowse(FlowSource.ID)

            val failed = browse.await("the failure") { it.error != null && !it.paging.isLoading }
            assertEquals(ErrorKind.Source, failed.error?.kind)
            assertTrue(failed.items.isEmpty())
            assertNull(failed.emptyReason)

            browse.send(SourceBrowseEvent.ContinueLoading)
            val loaded = browse.await("the retry") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertNull(loaded.error)
            assertEquals(listOf("berserk", "vagabond"), loaded.ids)
            assertEquals(2, calls.get())
        }
}
