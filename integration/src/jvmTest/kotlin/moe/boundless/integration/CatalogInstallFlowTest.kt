package moe.boundless.integration

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SourceContentRating
import moe.boundless.feature.browse.BrowseHomeDestination
import moe.boundless.feature.browse.BrowseHomeEvent
import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.ListingInstallStatus
import moe.boundless.feature.sources.catalog.RepoCatalogEvent
import moe.boundless.feature.sources.home.SourcesDestination
import moe.boundless.feature.sources.home.SourcesHomeEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A reader adds a repository, installs a source from its catalog and finds it on the Sources screen and in Browse. Every
 * class between the screens and the fake network is the production one, the script engine included.
 */
class CatalogInstallFlowTest {
    private val flow = FlowSource.published

    @Test
    fun `a repository added on the Sources screen opens its catalog and a source installs from it`() =
        flowTest { graph ->
            graph.publish(flow)
            val home = graph.sourcesHome()
            val first = home.await("the first load") { it.isLoaded }
            assertEquals(0, first.installedCount)
            assertTrue(first.installed.isEmpty())

            home.send(SourcesHomeEvent.AddRepoUrlChanged(REPO_URL))
            home.send(SourcesHomeEvent.AddRepo)
            home.await("the terms") { it.pendingRepo != null }
            home.send(SourcesHomeEvent.ConfirmAddRepo)
            val added = home.await("the catalog to open") { it.navRequest != null }
            assertEquals(SourcesDestination.RepoCatalog(REPO_URL), added.navRequest?.destination)
            assertEquals("", added.addRepoUrl)
            assertEquals(listOf(REPO_URL), home.await("the repository to be listed") { it.repos.isNotEmpty() }.repos.map { it.url })

            val catalog = graph.repoCatalog(REPO_URL)
            val listed = catalog.await("the manifest") { it.phase == CatalogPhase.Ready }
            val row = listed.rows.single()
            assertEquals("flow", row.id)
            assertEquals("Flow Source", row.name)
            assertEquals(ListingInstallStatus.NotInstalled, row.status)
            assertNull(row.installedVersion)

            catalog.send(RepoCatalogEvent.Install("flow"))
            val installed = catalog.await("the row to read installed") { it.rows.singleOrNull()?.status == ListingInstallStatus.Installed }
            assertEquals("1.0.0", installed.rows.single().installedVersion)
            assertEquals("Installed Flow Source", installed.message?.text)
            catalog.send(RepoCatalogEvent.MessageShown(installed.message!!.id))
            catalog.await("the message to clear") { it.message == null }

            val onSources = home.await("the Sources screen to list it") { it.installed.isNotEmpty() }
            val item = onSources.installed.single()
            assertEquals("flow", item.id)
            assertEquals("Flow Source", item.name)
            assertEquals("1.0.0", item.version)
            assertEquals(SourceContentRating.Safe, item.rating)
            assertTrue(item.enabled)
            assertFalse(item.pinned)
            assertEquals(1, onSources.installedCount)

            val stored = assertNotNull(graph.installed.get("flow"))
            assertEquals(listOf(FlowSource.HOST), stored.hosts)
            assertEquals(FlowSource.code, graph.installed.sourceCode("flow"))
        }

    @Test
    fun `the Browse tab lists an installed source and opening it asks for its screen`() =
        flowTest { graph ->
            graph.install(flow)
            val browse = graph.browseHome()

            val loaded = browse.await("the sources") { it.isLoaded && it.sources.isNotEmpty() }
            val source = loaded.sources.single()
            assertEquals("flow", source.id)
            assertEquals("Flow Source", source.name)
            assertFalse(source.locked)

            browse.send(BrowseHomeEvent.OpenSource("flow"))
            val asked = browse.await("the navigation request") { it.navRequest != null }
            assertEquals(BrowseHomeDestination.OpenSource("flow"), asked.navRequest?.destination)
            browse.send(BrowseHomeEvent.NavHandled(asked.navRequest!!.id))
            assertNull(browse.await("the request to clear") { it.navRequest == null }.navRequest)
        }

    @Test
    fun `a new version shows as an update and installing it runs the new code`() =
        flowTest { graph ->
            graph.install(flow)
            val catalog = graph.repoCatalog()
            catalog.await("the manifest") { it.phase == CatalogPhase.Ready }
            assertEquals(listOf("Recent", "Popular"), graph.client("flow").feeds.map { it.name })

            graph.publish(flow.copy(version = "1.1.0", code = FlowSource.updatedCode))
            catalog.send(RepoCatalogEvent.Refresh)
            val offered = catalog.await("the update to show") { it.rows.singleOrNull()?.status == ListingInstallStatus.UpdateAvailable }
            assertEquals("1.0.0", offered.rows.single().installedVersion)
            assertEquals("1.1.0", offered.rows.single().version)

            catalog.send(RepoCatalogEvent.Install("flow"))
            val updated = catalog.await("the row to read installed") { it.rows.singleOrNull()?.status == ListingInstallStatus.Installed }
            assertEquals("1.1.0", updated.rows.single().installedVersion)
            assertEquals(FlowSource.updatedCode, graph.installed.sourceCode("flow"))
            assertEquals(listOf("Latest", "Popular"), graph.client("flow").feeds.map { it.name })
        }

    @Test
    fun `the Sources screen checks one source for an update and reports it`() =
        flowTest { graph ->
            graph.install(flow)
            val home = graph.sourcesHome()
            home.await("the source") { it.installed.isNotEmpty() }

            home.send(SourcesHomeEvent.CheckForUpdate("flow"))
            val upToDate = home.await("the answer") { it.message != null }
            assertEquals("Flow Source is already up to date.", upToDate.message?.text)
            home.send(SourcesHomeEvent.MessageShown(upToDate.message!!.id))
            home.await("the message to clear") { it.message == null }

            graph.publish(flow.copy(version = "1.1.0", code = FlowSource.updatedCode))
            home.send(SourcesHomeEvent.CheckForUpdate("flow"))
            val updated = home.await("the answer") { it.message != null }
            assertEquals("Updated Flow Source to the latest version.", updated.message?.text)
            assertEquals(
                "1.1.0",
                home
                    .await("the new version") { it.installed.singleOrNull()?.version == "1.1.0" }
                    .installed
                    .single()
                    .version,
            )
        }

    @Test
    fun `removing a source on the Sources screen takes it out of Browse and the catalog`() =
        flowTest { graph ->
            graph.install(flow)
            val home = graph.sourcesHome()
            val browse = graph.browseHome()
            val catalog = graph.repoCatalog()
            home.await("the source") { it.installed.isNotEmpty() }
            browse.await("the source") { it.sources.isNotEmpty() }
            catalog.await("the installed row") { it.rows.singleOrNull()?.status == ListingInstallStatus.Installed }

            home.send(SourcesHomeEvent.RemoveSource("flow"))

            assertEquals(0, home.await("the Sources screen to empty") { it.isLoaded && it.installedCount == 0 }.installedCount)
            assertTrue(browse.await("Browse to empty") { it.sources.isEmpty() }.sources.isEmpty())
            val row = catalog.await("the row to read not installed") { it.rows.singleOrNull()?.status == ListingInstallStatus.NotInstalled }
            assertNull(row.rows.single().installedVersion)
            assertNull(graph.installed.get("flow"))
            assertNull(graph.installed.sourceCode("flow"))
        }

    @Test
    fun `a restricted listing stays out of the catalog and cannot be installed until restricted content is unlocked`() =
        flowTest { graph ->
            val adult = flow.copy(id = "adult", name = "Adult Source", rating = "adult")
            graph.publish(flow)
            graph.publish(adult)
            val catalog = graph.repoCatalog()

            val locked = catalog.await("the manifest") { it.phase == CatalogPhase.Ready }
            assertEquals(listOf("flow"), locked.rows.map { it.id })
            assertEquals(1, locked.hiddenRestricted)

            val refused = graph.installer.install(REPO_URL, graph.listing("adult"))
            assertIs<AppError.Blocked>(refused.error())
            assertNull(graph.installed.get("adult"))

            graph.contentPreferences.setUnrestrictedUnlocked(true)
            graph.contentPreferences.setShowAdultSources(true)
            val open = catalog.await("the restricted listing to show") { state -> state.rows.any { it.id == "adult" } }
            assertEquals(listOf("adult", "flow"), open.rows.map { it.id }.sorted())
            assertEquals(0, open.hiddenRestricted)

            catalog.send(RepoCatalogEvent.Install("adult"))
            catalog.await("the restricted row to read installed") { state ->
                state.rows.firstOrNull { it.id == "adult" }?.status == ListingInstallStatus.Installed
            }
            assertEquals(
                SourceContentRating.Restricted,
                graph.installed.installed
                    .first()
                    .single()
                    .rating,
            )
        }
}
