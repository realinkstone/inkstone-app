package moe.boundless.integration

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The content rules over the real graph: a title is hidden or blurred by what the source declared, by the reader's
 * settings and by whether they are signed in, and a locked restricted source is not opened at all.
 */
class ContentGateFlowTest {
    // These flows are about the grid under the feed row, so they open the screen in the Top Bar layout.
    private suspend fun RealGraph.topBarBrowse(sourceId: String): Screen<SourceBrowseUiState, SourceBrowseEvent> {
        appearancePreferences.update { it.copy(browseLayout = BrowseLayout.TopBar) }
        return sourceBrowse(sourceId)
    }

    private val api = FlowSource.API

    private val SourceBrowseUiState.ids: List<String> get() = items.map { it.mangaId }

    private fun RealGraph.seriesRequests(): List<String> = network.requestsTo("$api/series?").map { it.url }

    @Test
    fun `a mature title is hidden when signed out and blurred once signed in while a restricted one stays hidden`() =
        flowTest { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)
            val browse = graph.topBarBrowse(FlowSource.ID)

            val signedOut = browse.await("the page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertEquals(listOf("berserk", "vagabond", "monster"), signedOut.ids)
            assertTrue(signedOut.items.none { it.coverBlurred })

            graph.account.set(true)
            val signedIn = browse.await("the mature title to show") { "oldboy" in it.ids }
            assertEquals(listOf("berserk", "vagabond", "oldboy", "monster"), signedIn.ids)
            val mature = signedIn.items.single { it.mangaId == "oldboy" }
            assertTrue(mature.coverBlurred)
            assertEquals(ContentRating.Mature, mature.rating)
            assertFalse("gantz" in signedIn.ids)
            // The rules were applied to the titles already loaded: the source was not asked again.
            assertEquals(1, graph.seriesRequests().size)
        }

    @Test
    fun `a blurred cover opens only after the reader reveals it`() =
        flowTest(signedIn = true) { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)
            val browse = graph.topBarBrowse(FlowSource.ID)
            browse.await("the page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }

            browse.send(SourceBrowseEvent.OpenTitle("oldboy"))
            browse.send(SourceBrowseEvent.RevealCover("oldboy"))
            val revealed = browse.await("the cover to show") { state -> state.items.any { it.mangaId == "oldboy" && !it.coverBlurred } }
            assertNull(revealed.navRequest)

            browse.send(SourceBrowseEvent.OpenTitle("oldboy"))
            assertNotNull(browse.await("the navigation request") { it.navRequest != null }.navRequest)
        }

    @Test
    fun `unlocking restricted content and choosing to show it brings a restricted title in`() =
        flowTest(signedIn = true) { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)
            val browse = graph.topBarBrowse(FlowSource.ID)
            assertFalse("gantz" in browse.await("the page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }.ids)

            graph.contentPreferences.setUnrestrictedUnlocked(true)
            graph.contentPreferences.setAction(ContentRating.Restricted, ContentAction.Show)
            val shown = browse.await("the restricted title to show") { "gantz" in it.ids }
            assertFalse(shown.items.single { it.mangaId == "gantz" }.coverBlurred)
            assertEquals(1, graph.seriesRequests().size)
        }

    @Test
    fun `a locked restricted source sends no request and opens once restricted content is unlocked`() =
        flowTest { graph ->
            FlowSite(FlowTitles.standard).serve(graph.network)
            graph.contentPreferences.setUnrestrictedUnlocked(true)
            graph.install(FlowSource.published.copy(id = "adult", rating = "adult"))
            graph.contentPreferences.setUnrestrictedUnlocked(false)

            val home = graph.browseHome()
            assertTrue(
                home
                    .await("the source") { it.sources.isNotEmpty() }
                    .sources
                    .single()
                    .locked,
            )

            val browse = graph.topBarBrowse("adult")
            val locked = browse.await("the lock") { it.availability == BrowseAvailability.Locked }
            assertTrue(locked.items.isEmpty())
            val series = graph.series(SeriesRef("adult", "berserk"))
            series.await("the page to read unavailable") { it.phase == SeriesPhase.SourceUnavailable }
            assertTrue(graph.network.requestsTo(api).isEmpty())

            graph.contentPreferences.setUnrestrictedUnlocked(true)
            val open = browse.await("the page") { it.availability == BrowseAvailability.Ready && it.paging.pagesLoaded == 1 }
            assertEquals(listOf("berserk", "vagabond"), open.ids)
            assertFalse(
                home
                    .await("the source to unlock") { state -> state.sources.none { it.locked } }
                    .sources
                    .single()
                    .locked,
            )
        }

    @Test
    fun `a title the rules hide is blocked on its series page and a mature one is blurred`() =
        flowTest { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)

            val hiddenForNow = graph.series(SeriesRef(FlowSource.ID, "oldboy"))
            val blocked = hiddenForNow.await("the block") { it.phase == SeriesPhase.Blocked }
            assertNull(blocked.header)

            graph.account.set(true)
            val ready = hiddenForNow.await("the page") { it.phase == SeriesPhase.Ready }
            assertEquals("Oldboy", ready.header?.title)
            assertEquals(ContentRating.Mature, ready.header?.rating)
            assertTrue(ready.header!!.coverBlurred)

            hiddenForNow.send(SeriesEvent.RevealCover)
            assertFalse(hiddenForNow.await("the cover to show") { it.header?.coverBlurred == false }.header!!.coverBlurred)
        }
}
