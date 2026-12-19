package moe.boundless.feature.sources.catalog

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testListing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepoCatalogInstallTest {
    private fun one() = manifestOf(testListing(id = "ext", name = "Some Source", version = "1.0.0"))

    @Test
    fun `install status goes from not installed to installing to installed live`() =
        runCatalogTest(manifest = one()) {
            assertEquals(ListingInstallStatus.NotInstalled, row("ext").status)
            installer.installGate = CompletableDeferred()

            send(RepoCatalogEvent.Install("ext"))

            assertEquals(ListingInstallStatus.Installing, row("ext").status)
            assertEquals(listOf(REPO to "ext"), installer.installs.map { it.first to it.second.id })

            installer.installGate?.complete(Unit)
            settle()

            assertEquals(ListingInstallStatus.Installed, row("ext").status)
            assertEquals("1.0.0", row("ext").installedVersion)
        }

    @Test
    fun `an update shows installing with the installed version and then the new one`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "ext", name = "Some Source", version = "2.0.0")),
            installed = listOf(testInstalled(id = "ext", version = "1.0.0")),
        ) {
            assertEquals(ListingInstallStatus.UpdateAvailable, row("ext").status)
            installer.installGate = CompletableDeferred()

            send(RepoCatalogEvent.Install("ext"))

            assertEquals(ListingInstallStatus.Installing, row("ext").status)
            assertEquals("1.0.0", row("ext").installedVersion)

            installer.installGate?.complete(Unit)
            settle()

            assertEquals(ListingInstallStatus.Installed, row("ext").status)
            assertEquals("2.0.0", row("ext").installedVersion)
        }

    @Test
    fun `a finished install says so`() =
        runCatalogTest(manifest = one()) {
            send(RepoCatalogEvent.Install("ext"))

            assertEquals("Installed Some Source", state.message?.text)
            assertFalse(state.message!!.isError)
        }

    @Test
    fun `an install failure becomes an error message and the row can be installed again`() =
        runCatalogTest(manifest = one()) {
            installer.installFailure = AppError.Http(500, "Could not download Some Source (HTTP 500).")

            send(RepoCatalogEvent.Install("ext"))

            assertEquals("Could not download Some Source (HTTP 500).", state.message?.text)
            assertTrue(state.message!!.isError)
            assertEquals(ListingInstallStatus.NotInstalled, row("ext").status)
        }

    @Test
    fun `every kind of install failure shows the text of the error`() =
        runCatalogTest(manifest = one()) {
            val failures =
                listOf(
                    AppError.Blocked("\"Some Source\" is a restricted-content source."),
                    AppError.Http(404, "Source code returned HTTP 404."),
                    AppError.Parse("The source code did not match its checksum."),
                    AppError.Storage("Could not save \"Some Source\"."),
                )
            for (failure in failures) {
                installer.installFailure = failure

                send(RepoCatalogEvent.Install("ext"))

                assertEquals(failure.message, state.message?.text)
                assertTrue(state.message!!.isError)
                assertEquals(ListingInstallStatus.NotInstalled, row("ext").status)
            }
        }

    @Test
    fun `a restricted listing the installer refuses is a blocked message even when the list shows it`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "adult", name = "Adult", rating = SourceContentRating.Restricted)),
            rules = unlockedRules(),
        ) {
            send(RepoCatalogEvent.Install("adult"))

            assertTrue(state.message!!.isError)
            assertTrue(state.message!!.text.contains("restricted"))
            assertEquals(ListingInstallStatus.NotInstalled, row("adult").status)
        }

    @Test
    fun `installing a restricted listing works once the installer allows it`() =
        runCatalogTest(
            manifest = manifestOf(testListing(id = "adult", name = "Adult", rating = SourceContentRating.Restricted)),
            rules = unlockedRules(),
        ) {
            installer.restrictedUnlocked = true

            send(RepoCatalogEvent.Install("adult"))

            assertEquals("Installed Adult", state.message?.text)
            assertEquals(ListingInstallStatus.Installed, row("adult").status)
        }

    @Test
    fun `installing an id the catalog does not list does nothing`() =
        runCatalogTest(manifest = one()) {
            send(RepoCatalogEvent.Install("missing"))

            assertTrue(installer.installs.isEmpty())
            assertNull(state.message)
        }

    @Test
    fun `installing the same source twice while it installs runs one install`() =
        runCatalogTest(manifest = one()) {
            installer.installGate = CompletableDeferred()

            send(RepoCatalogEvent.Install("ext"))
            send(RepoCatalogEvent.Install("ext"))
            installer.installGate?.complete(Unit)
            settle()

            assertEquals(1, installer.installs.size)
        }

    @Test
    fun `two different sources can install at the same time`() =
        runCatalogTest(manifest = manifestOf(testListing(id = "a", name = "A"), testListing(id = "b", name = "B"))) {
            installer.installGate = CompletableDeferred()

            send(RepoCatalogEvent.Install("a"))
            send(RepoCatalogEvent.Install("b"))

            assertEquals(ListingInstallStatus.Installing, row("a").status)
            assertEquals(ListingInstallStatus.Installing, row("b").status)

            installer.installGate?.complete(Unit)
            settle()

            assertEquals(ListingInstallStatus.Installed, row("a").status)
            assertEquals(ListingInstallStatus.Installed, row("b").status)
        }

    @Test
    fun `an install remembers a repository that is not saved yet`() =
        runCatalogTest(manifest = one()) {
            send(RepoCatalogEvent.Install("ext"))

            assertEquals(listOf(SavedRepo(REPO, "example.com")), repos.repos.first())
        }

    @Test
    fun `an install leaves a saved repository alone`() =
        runCatalogTest(manifest = one(), saved = listOf(SavedRepo(REPO, "My own name"))) {
            send(RepoCatalogEvent.Install("ext"))

            assertEquals(listOf(SavedRepo(REPO, "My own name")), repos.repos.first())
        }

    @Test
    fun `a failed install saves no repository`() =
        runCatalogTest(manifest = one()) {
            installer.installFailure = AppError.Network("offline")

            send(RepoCatalogEvent.Install("ext"))

            assertTrue(repos.repos.first().isEmpty())
        }

    @Test
    fun `a message clears only for its own id`() =
        runCatalogTest(manifest = one()) {
            send(RepoCatalogEvent.Install("ext"))
            val id = state.message!!.id

            send(RepoCatalogEvent.MessageShown(id + 1))
            assertEquals(id, state.message?.id)

            send(RepoCatalogEvent.MessageShown(id))
            assertNull(state.message)
        }

    @Test
    fun `a newer message replaces the one on screen and the old id no longer clears`() =
        runCatalogTest(manifest = one()) {
            installer.installFailure = AppError.Network("offline")
            send(RepoCatalogEvent.Install("ext"))
            val first = state.message!!.id
            send(RepoCatalogEvent.Install("ext"))
            val second = state.message!!.id

            assertNotEquals(first, second)

            send(RepoCatalogEvent.MessageShown(first))

            assertNotNull(state.message)
        }

    @Test
    fun `leaving while an install is suspended lets it finish and shows no message`() =
        runCatalogTest(manifest = one()) {
            installer.installGate = CompletableDeferred()
            send(RepoCatalogEvent.Install("ext"))
            assertEquals(1, installer.installs.size)

            leave()
            installer.installGate?.complete(Unit)
            settle()

            assertNull(state.message)
            assertNotNull(installedStore.get("ext"))
            assertEquals(listOf(SavedRepo(REPO, "example.com")), repos.repos.first())
        }

    @Test
    fun `leaving while an install is suspended and fails shows no message either`() =
        runCatalogTest(manifest = one()) {
            installer.installGate = CompletableDeferred()
            installer.installFailure = AppError.Network("offline")
            send(RepoCatalogEvent.Install("ext"))

            leave()
            installer.installGate?.complete(Unit)
            settle()

            assertNull(state.message)
            assertNull(installedStore.get("ext"))
        }
}
