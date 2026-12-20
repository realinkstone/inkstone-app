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
 * The content rules over the real graph: a title is hidden or blurred by what the source declared and by the reader's
 * settings. Signing in changes nothing and no source is locked in Inkstone.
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
    fun `a mature title is blurred signed out and hidden once the reader hides mature while a restricted one stays hidden`() =
        flowTest { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)
            val browse = graph.topBarBrowse(FlowSource.ID)

            val signedOut = browse.await("the page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertEquals(listOf("berserk", "vagabond", "oldboy", "monster"), signedOut.ids)
            val mature = signedOut.items.single { it.mangaId == "oldboy" }
            assertTrue(mature.coverBlurred)
            assertEquals(ContentRating.Mature, mature.rating)
            assertFalse("gantz" in signedOut.ids)

            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            val hidden = browse.await("the mature title to leave") { "oldboy" !in it.ids }
            assertEquals(listOf("berserk", "vagabond", "monster"), hidden.ids)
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
    fun `a restricted source is never locked whatever the stored unlock flag says`() =
        flowTest { graph ->
            FlowSite(FlowTitles.standard).serve(graph.network)
            graph.install(FlowSource.published.copy(id = "adult", rating = "adult"))
            graph.contentPreferences.setUnrestrictedUnlocked(false)

            val home = graph.browseHome()
            assertFalse(
                home
                    .await("the source") { it.sources.isNotEmpty() }
                    .sources
                    .single()
                    .locked,
            )

            val browse = graph.topBarBrowse("adult")
            val open = browse.await("the page") { it.availability == BrowseAvailability.Ready && it.paging.pagesLoaded == 1 }
            assertEquals(listOf("berserk", "vagabond"), open.ids)
            val series = graph.series(SeriesRef("adult", "berserk"))
            series.await("the page to read") { it.phase == SeriesPhase.Ready }
        }

    @Test
    fun `a title the rules hide is blocked on its series page and a mature one is blurred`() =
        flowTest { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)
            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)

            val hiddenForNow = graph.series(SeriesRef(FlowSource.ID, "oldboy"))
            val blocked = hiddenForNow.await("the block") { it.phase == SeriesPhase.Blocked }
            assertNull(blocked.header)

            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Blur)
            val ready = hiddenForNow.await("the page") { it.phase == SeriesPhase.Ready }
            assertEquals("Oldboy", ready.header?.title)
            assertEquals(ContentRating.Mature, ready.header?.rating)
            assertTrue(ready.header!!.coverBlurred)

            hiddenForNow.send(SeriesEvent.RevealCover)
            assertFalse(hiddenForNow.await("the cover to show") { it.header?.coverBlurred == false }.header!!.coverBlurred)
        }
}
