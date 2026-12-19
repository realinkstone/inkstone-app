package moe.boundless.feature.sources.catalog

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.testing.testListing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepoCatalogLoadTest {
    private fun catalogSources() =
        manifestOf(
            testListing(id = "cat-alpha", name = "Catalog Alpha"),
            testListing(id = "cat-beta", name = "Catalog Beta"),
            testListing(id = "cat-gamma", name = "Catalog Gamma"),
        )

    @Test
    fun `the catalog starts loading for the repository it was opened with and then lists its sources`() =
        runCatalogTest(manifest = catalogSources(), settle = false) {
            assertEquals(CatalogPhase.Loading, state.phase)
            assertEquals(REPO, state.repoUrl)
            assertTrue(state.rows.isEmpty())

            settle()

            assertEquals(CatalogPhase.Ready, state.phase)
            assertEquals(listOf("Catalog Alpha", "Catalog Beta", "Catalog Gamma"), state.rows.map { it.name })
        }

    @Test
    fun `the catalog sources of the layout test are listed and none is installed`() =
        runCatalogTest(manifest = catalogSources()) {
            assertEquals(listOf("cat-alpha", "cat-beta", "cat-gamma"), rowIds)
            assertTrue(state.rows.all { it.status == ListingInstallStatus.NotInstalled })
            assertTrue(state.rows.all { it.installedVersion == null })
            assertEquals(3, state.totalListed)
        }

    @Test
    fun `the repository is named by its host`() =
        runCatalogTest {
            assertEquals("example.com", state.repoName)
        }

    @Test
    fun `the manifest of the opened repository is the one fetched`() =
        runCatalogTest(manifest = catalogSources()) {
            assertEquals(listOf(REPO), fakeCatalog.requested)
        }

    @Test
    fun `sources list safe first and then A to Z`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(id = "z", name = "zeta"),
                    testListing(id = "m", name = "Mature One", rating = SourceContentRating.Mature),
                    testListing(id = "a", name = "Alpha"),
                    testListing(id = "b", name = "bravo"),
                    testListing(id = "m2", name = "Another Mature", rating = SourceContentRating.Mature),
                ),
        ) {
            assertEquals(listOf("a", "b", "z", "m2", "m"), rowIds)
        }

    @Test
    fun `a repository that lists nothing is ready with nothing listed`() =
        runCatalogTest(manifest = manifestOf()) {
            assertEquals(CatalogPhase.Ready, state.phase)
            assertTrue(state.rows.isEmpty())
            assertEquals(0, state.totalListed)
            assertEquals(0, state.hiddenRestricted)
        }

    @Test
    fun `a failed manifest is a failed phase with the error and no rows`() =
        runCatalogTest(manifest = Outcome.Failure(AppError.Http(404, "Repo manifest returned HTTP 404."))) {
            assertEquals(CatalogPhase.Failed, state.phase)
            assertEquals("Repo manifest returned HTTP 404.", state.error?.message)
            assertEquals(ErrorKind.Http, state.error?.kind)
            assertTrue(state.rows.isEmpty())
            assertEquals(0, state.totalListed)
        }

    @Test
    fun `refresh retries a failed manifest`() =
        runCatalogTest(manifest = Outcome.Failure(AppError.Network("Could not reach that repo. Check the URL and your connection."))) {
            assertEquals(CatalogPhase.Failed, state.phase)

            fakeCatalog.listings[REPO] = catalogSources()
            send(RepoCatalogEvent.Refresh)

            assertEquals(CatalogPhase.Ready, state.phase)
            assertNull(state.error)
            assertEquals(3, state.rows.size)
            assertEquals(listOf(REPO, REPO), fakeCatalog.requested)
        }

    @Test
    fun `refresh shows loading until the manifest arrives`() =
        runCatalogTest(manifest = catalogSources()) {
            fakeCatalog.gate = CompletableDeferred()

            send(RepoCatalogEvent.Refresh)

            assertEquals(CatalogPhase.Loading, state.phase)

            fakeCatalog.gate?.complete(Unit)
            settle()

            assertEquals(CatalogPhase.Ready, state.phase)
        }

    @Test
    fun `refresh clears the error while it loads`() =
        runCatalogTest(manifest = Outcome.Failure(AppError.Network("offline"))) {
            fakeCatalog.gate = CompletableDeferred()

            send(RepoCatalogEvent.Refresh)

            assertEquals(CatalogPhase.Loading, state.phase)
            assertNull(state.error)
        }

    @Test
    fun `a refresh that finds fewer sources shows only those`() =
        runCatalogTest(manifest = catalogSources()) {
            fakeCatalog.listings[REPO] = manifestOf(testListing(id = "cat-alpha", name = "Catalog Alpha"))

            send(RepoCatalogEvent.Refresh)

            assertEquals(listOf("cat-alpha"), rowIds)
            assertEquals(1, state.totalListed)
        }

    @Test
    fun `a stale response from an earlier refresh is dropped`() {
        val scripted = ScriptedCatalog()
        runCatalogTest(catalog = scripted) {
            send(RepoCatalogEvent.Refresh)
            assertEquals(2, scripted.answers.size)

            scripted.answers[1].complete(manifestOf(testListing(id = "new", name = "New")))
            settle()
            assertEquals(listOf("new"), rowIds)

            scripted.answers[0].complete(manifestOf(testListing(id = "old", name = "Old")))
            settle()

            assertEquals(listOf("new"), rowIds)
            assertEquals(CatalogPhase.Ready, state.phase)
        }
    }

    @Test
    fun `a stale failure from an earlier refresh does not replace newer rows`() {
        val scripted = ScriptedCatalog()
        runCatalogTest(catalog = scripted) {
            send(RepoCatalogEvent.Refresh)

            scripted.answers[1].complete(manifestOf(testListing(id = "new", name = "New")))
            settle()
            scripted.answers[0].complete(Outcome.Failure(AppError.Network("offline")))
            settle()

            assertEquals(CatalogPhase.Ready, state.phase)
            assertNull(state.error)
            assertEquals(listOf("new"), rowIds)
        }
    }

    @Test
    fun `a manifest that repeats an id lists it once and the first listing wins`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(id = "dup", name = "First", version = "1.0.0"),
                    testListing(id = "other", name = "Other"),
                    testListing(id = "dup", name = "Second", version = "2.0.0"),
                ),
        ) {
            assertEquals(listOf("dup", "other"), rowIds.sorted())
            assertEquals(1, state.rows.count { it.id == "dup" })
            assertEquals("First", row("dup").name)
            assertEquals("1.0.0", row("dup").version)
            assertEquals(2, state.totalListed)
        }

    @Test
    fun `the counts of a manifest that repeats an id count the kept listings`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(id = "hidden", name = "Hidden", rating = SourceContentRating.Restricted),
                    testListing(id = "hidden", name = "Hidden Again", rating = SourceContentRating.Restricted),
                    testListing(id = "shown", name = "Shown"),
                    testListing(id = "shown", name = "Shown Again"),
                ),
        ) {
            assertEquals(listOf("shown"), rowIds)
            assertEquals(1, state.totalListed)
            assertEquals(1, state.hiddenRestricted)
        }

    @Test
    fun `a repeated id keeps the first listing even when the later one has a lower rating`() =
        runCatalogTest(
            manifest =
                manifestOf(
                    testListing(id = "dup", name = "Adult", rating = SourceContentRating.Restricted),
                    testListing(id = "dup", name = "Innocent"),
                ),
        ) {
            assertTrue(state.rows.isEmpty())
            assertEquals(1, state.hiddenRestricted)
        }

    @Test
    fun `the first load is traced from the request to the first rows`() =
        runCatalogTest(manifest = catalogSources(), settle = false) {
            assertEquals(listOf("begin screen.repoCatalog.load"), tracer.events)

            settle()

            assertEquals(listOf("begin screen.repoCatalog.load", "end screen.repoCatalog.load"), tracer.events)
        }

    @Test
    fun `a failed first load ends the trace too`() =
        runCatalogTest(manifest = Outcome.Failure(AppError.Network("offline"))) {
            assertEquals(listOf("begin screen.repoCatalog.load", "end screen.repoCatalog.load"), tracer.events)
        }

    @Test
    fun `a refresh is not traced again`() =
        runCatalogTest(manifest = catalogSources()) {
            send(RepoCatalogEvent.Refresh)

            assertEquals(listOf("begin screen.repoCatalog.load", "end screen.repoCatalog.load"), tracer.events)
        }

    @Test
    fun `leaving before the first rows ends the span`() =
        runCatalogTest(manifest = catalogSources(), settle = false) {
            leave()

            assertEquals(listOf("begin screen.repoCatalog.load", "end screen.repoCatalog.load"), tracer.events)
        }

    @Test
    fun `the manifest is fetched and the rows are built on the default dispatcher`() =
        runCatalogTest(manifest = catalogSources(), settle = false) {
            assertEquals(0, defaultLane.dispatched)

            settle()

            assertTrue(defaultLane.dispatched > 0)
            assertEquals(3, state.rows.size)
        }
}
