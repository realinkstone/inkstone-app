package moe.boundless.integration

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.sources.catalog.CatalogPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The Settings tab over the real preferences: a choice made there applies to the screens that are open underneath at once,
 * with no new request to a source, and the screen says which floors make a choice moot.
 */
class SettingsFlowTest {
    private val SourceBrowseUiState.ids: List<String> get() = items.map { it.mangaId }

    @Test
    fun `a rating action changed in Settings is applied to the open browse screen without a new request`() =
        flowTest(signedIn = true) { graph ->
            FlowSite(FlowTitles.gated, perPage = 10).serve(graph.network)
            graph.install(FlowSource.published)
            val browse = graph.sourceBrowse(FlowSource.ID)
            val settings = graph.settingsScreen()
            val loaded = browse.await("the page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            assertTrue(loaded.items.single { it.mangaId == "oldboy" }.coverBlurred)
            assertEquals(ContentAction.Blur, settings.await("the settings") { it.isLoaded }.content.matureAction)
            val requests = graph.network.requestsTo(FlowSource.API).size

            settings.send(SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Show))
            val shown = browse.await("the cover to show") { state -> state.items.any { it.mangaId == "oldboy" && !it.coverBlurred } }
            assertEquals(listOf("berserk", "vagabond", "oldboy", "monster"), shown.ids)

            settings.send(SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Hide))
            assertEquals(
                listOf("berserk", "vagabond", "monster"),
                browse.await("the title to go") { "oldboy" !in it.ids }.ids,
            )

            settings.send(SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Blur))
            assertTrue(
                browse
                    .await(
                        "the cover to blur",
                    ) { state -> state.items.any { it.mangaId == "oldboy" && it.coverBlurred } }
                    .items
                    .isNotEmpty(),
            )
            assertEquals(requests, graph.network.requestsTo(FlowSource.API).size)
        }

    @Test
    fun `the settings screen shows no floor and offers the adult sources switch from the start`() =
        flowTest { graph ->
            val settings = graph.settingsScreen()

            val fresh = settings.await("the settings") { it.isLoaded }.content
            assertFalse(fresh.matureLocked)
            assertFalse(fresh.restrictedLocked)
            assertTrue(fresh.canShowAdultSources)
            assertEquals(ContentAction.Blur, fresh.matureAction)
            assertEquals(ContentAction.Hide, fresh.restrictedAction)

            // Signing in changes nothing here in Inkstone.
            graph.account.set(true)
            graph.contentPreferences.setAction(ContentRating.Mature, ContentAction.Hide)
            val after = settings.await("the new action") { it.content.matureAction == ContentAction.Hide }.content
            assertFalse(after.matureLocked)
            assertFalse(after.restrictedLocked)
            assertTrue(after.canShowAdultSources)
        }

    @Test
    fun `showing restricted sources in Settings puts their listings in the open catalog`() =
        flowTest { graph ->
            graph.publish(FlowSource.published)
            graph.publish(FlowSource.published.copy(id = "adult", name = "Adult Source", rating = "adult"))
            graph.contentPreferences.setUnrestrictedUnlocked(true)
            val catalog = graph.repoCatalog()
            val settings = graph.settingsScreen()
            val before = catalog.await("the manifest") { it.phase == CatalogPhase.Ready }
            assertEquals(listOf("flow"), before.rows.map { it.id })
            assertEquals(1, before.hiddenRestricted)

            settings.send(SettingsEvent.SetShowAdultSources(true))

            val after = catalog.await("the restricted listing") { state -> state.rows.any { it.id == "adult" } }
            assertEquals(0, after.hiddenRestricted)
            assertEquals(1, graph.network.requestsTo("$REPO_URL/versioning.json").size)
        }
}
