package moe.boundless.integration

import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.sources.settings.SettingsFieldUi
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceSettingsDestination
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A source's settings screen over the real installer, stores and engine: a secure value is written to the secret store and
 * the source reads it on its very next call, while the state of the screen never holds it.
 */
class SourceSettingsFlowTest {
    private val api = FlowSource.API
    private val token = "s3cret-token-value"

    private val SourceSettingsUiState.tokenField: SettingsFieldUi.Text
        get() = groups.single().fields.single() as SettingsFieldUi.Text

    private suspend fun RealGraph.openSettings(): Screen<SourceSettingsUiState, SourceSettingsEvent> {
        FlowSite(FlowTitles.standard).serve(network)
        install(FlowSource.published)
        return sourceSettings(FlowSource.ID)
    }

    private fun RealGraph.authorizationOf(url: String): String? =
        network
            .requestsTo(url)
            .single()
            .header("Authorization")

    @Test
    fun `a secure setting reaches the source on its next call while the state never holds it`() =
        flowTest { graph ->
            val screen = graph.openSettings()
            val untouched = screen.await("the form") { it.phase == SettingsPhase.Ready }
            assertTrue(untouched.tokenField.secure)
            assertEquals("", untouched.tokenField.value)
            assertFalse(untouched.tokenField.isSet)

            graph.client(FlowSource.ID).search(SourceSearchQuery(title = "berserk")).ok()
            assertNull(graph.authorizationOf("$api/series?feed=recent&page=1&q=berserk"))

            assertEquals(token, untouched.tokenField.textToCommit(token))
            screen.send(SourceSettingsEvent.SetText("token", token))
            val saved = screen.await("the value to be saved") { it.tokenField.isSet }
            assertEquals("", saved.tokenField.value)
            assertFalse(saved.toString().contains(token))
            assertEquals(token, graph.settings.get(FlowSource.ID, "token"))

            graph.client(FlowSource.ID).search(SourceSearchQuery(title = "vagabond")).ok()
            assertEquals("Bearer $token", graph.authorizationOf("$api/series?feed=recent&page=1&q=vagabond"))
            assertFalse(screen.state.toString().contains(token))
        }

    @Test
    fun `focusing a saved secret and leaving it commits nothing and removing it is an explicit action`() =
        flowTest { graph ->
            val screen = graph.openSettings()
            screen.await("the form") { it.phase == SettingsPhase.Ready }
            screen.send(SourceSettingsEvent.SetText("token", token))
            val saved = screen.await("the value to be saved") { it.tokenField.isSet }

            assertNull(saved.tokenField.textToCommit(""))
            assertEquals(token, graph.settings.get(FlowSource.ID, "token"))

            screen.send(SourceSettingsEvent.SetText("token", ""))
            val removed = screen.await("the value to be removed") { !it.tokenField.isSet }
            assertEquals("", removed.tokenField.value)
            assertEquals("", graph.settings.get(FlowSource.ID, "token").orEmpty())

            graph.client(FlowSource.ID).search(SourceSearchQuery(title = "monster")).ok()
            assertNull(graph.authorizationOf("$api/series?feed=recent&page=1&q=monster"))
        }

    @Test
    fun `switching a source off takes it out of Browse and its rating override hides its titles`() =
        flowTest { graph ->
            val screen = graph.openSettings()
            val browse = graph.sourceBrowse(FlowSource.ID)
            browse.await("the first page") { it.paging.pagesLoaded == 1 && !it.paging.isLoading }
            val home = graph.browseHome()
            home.await("the source") { it.sources.isNotEmpty() }
            screen.await("the form") { it.phase == SettingsPhase.Ready }

            screen.send(SourceSettingsEvent.SetEnabled(false))
            browse.await("the screen to read disabled") { it.availability == BrowseAvailability.Disabled }
            assertTrue(home.await("Browse to drop it") { it.sources.isEmpty() }.sources.isEmpty())

            screen.send(SourceSettingsEvent.SetEnabled(true))
            browse.await("the page to load again") { it.availability == BrowseAvailability.Ready && it.paging.pagesLoaded == 1 }

            // Inkstone locks no source: raised to restricted, its titles take the restricted action, which hides them by default.
            screen.send(SourceSettingsEvent.SetRatingOverride(SourceContentRating.Restricted))
            val hidden = browse.await("the titles to hide") { it.items.isEmpty() && it.emptyReason != null }
            assertEquals(BrowseAvailability.Ready, hidden.availability)
            assertFalse(
                home
                    .await("the source") { it.sources.isNotEmpty() }
                    .sources
                    .single()
                    .locked,
            )
        }

    @Test
    fun `removing a source clears its secret and closes the screen`() =
        flowTest { graph ->
            val screen = graph.openSettings()
            screen.await("the form") { it.phase == SettingsPhase.Ready }
            screen.send(SourceSettingsEvent.SetText("token", token))
            screen.await("the value to be saved") { it.tokenField.isSet }

            screen.send(SourceSettingsEvent.Remove)
            // The source leaving the list already reads as Removed, so the request to close is waited for too.
            val gone = screen.await("the screen to close") { it.phase == SettingsPhase.Removed && it.navRequest != null }

            assertEquals(SourceSettingsDestination.Close, gone.navRequest?.destination)
            assertNull(graph.installed.get(FlowSource.ID))
            assertTrue(graph.settings.all(FlowSource.ID).isEmpty())

            graph.install(FlowSource.published)
            assertNull(graph.settings.get(FlowSource.ID, "token"))
        }
}
