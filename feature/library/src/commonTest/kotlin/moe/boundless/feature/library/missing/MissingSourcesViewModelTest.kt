@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.missing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.missing.MatchKind
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeSavedRepoRepository
import moe.boundless.data.testing.FakeSourceCatalogRepository
import moe.boundless.data.testing.FakeSourceInstaller
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testListing
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Missing Sources page over fakes: what is missing, what the saved repositories offer, and what an install does. */
class MissingSourcesViewModelTest {
    private class Rig(
        scope: TestScope,
        repos: List<SavedRepo>,
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val library = FakeLibrary()
        val installed = FakeInstalledSourceRepository(listOf(testInstalled("here")))
        val savedRepos = FakeSavedRepoRepository(repos)
        val catalog = FakeSourceCatalogRepository()
        val installer = FakeSourceInstaller(installed)

        suspend fun save(
            source: String,
            count: Int,
            label: String = source,
        ) {
            for (i in 1..count) library.add(testNewEntry("m$i", sourceId = source, title = "$label $i").copy(sourceLabel = label))
        }

        fun open() =
            MissingSourcesViewModel(
                pages = library,
                installed = installed,
                repos = savedRepos,
                catalog = catalog,
                installer = installer,
                dispatchers = TestDispatcherProvider(dispatcher),
            )
    }

    private fun pageTest(
        repos: List<SavedRepo> = listOf(SavedRepo("r1", "Repo One")),
        block: suspend TestScope.(Rig) -> Unit,
    ) = runTest {
        val rig = Rig(this, repos)
        Dispatchers.setMain(rig.dispatcher)
        try {
            block(rig)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `the page lists the sources that are not installed with their title counts`() =
        pageTest { rig ->
            rig.save("here", 2)
            rig.save("gone", 3, label = "Gone Source")
            rig.save("local", 1)
            rig.catalog.listings["r1"] = Outcome.Success(emptyList())
            val model = rig.open()
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(MissingSourcesPhase.Ready, state.phase)
            assertEquals(listOf("gone"), state.rows.map { it.sourceId })
            assertEquals(3, state.rows.single().titleCount)
            assertEquals(3, state.titleCount)
            assertNull(state.rows.single().match)
        }

    @Test
    fun `a repository that lists the same id is found and installing it fixes the titles in place`() =
        pageTest { rig ->
            rig.save("gone", 3)
            rig.catalog.listings["r1"] = Outcome.Success(listOf(testListing("gone", "Gone")))
            val model = rig.open()
            advanceUntilIdle()
            val row =
                model.state.value.rows
                    .single()
            assertEquals(MatchKind.SameSource, row.match?.kind)
            assertTrue(row.fixesInPlace)
            assertEquals(1, model.state.value.installableInPlace)

            model.onEvent(MissingSourcesEvent.Install("gone"))
            advanceUntilIdle()

            assertEquals(listOf("r1" to "gone"), rig.installer.installs.map { it.first to it.second.id })
            assertTrue(
                model.state.value.rows
                    .isEmpty(),
            )
        }

    @Test
    fun `install all installs every source that fixes its titles and leaves a replacement`() =
        pageTest { rig ->
            rig.save("gone-a", 1)
            rig.save("gone-b", 1)
            rig.save("old-id", 1, label = "Hub Source")
            rig.catalog.listings["r1"] =
                Outcome.Success(listOf(testListing("gone-a"), testListing("gone-b"), testListing("new-id", "HubSource")))
            val model = rig.open()
            advanceUntilIdle()
            assertEquals(2, model.state.value.installableInPlace)

            model.onEvent(MissingSourcesEvent.InstallAll)
            advanceUntilIdle()

            assertEquals(
                setOf("gone-a", "gone-b"),
                rig.installer.installs
                    .map { it.second.id }
                    .toSet(),
            )
            assertEquals(
                listOf("old-id"),
                model.state.value.rows
                    .map { it.sourceId },
            )
        }

    @Test
    fun `a replacement under another id is installed and then offered as a migration target`() =
        pageTest { rig ->
            rig.save("old-id", 2, label = "Hub Source")
            rig.catalog.listings["r1"] = Outcome.Success(listOf(testListing("new-id", "HubSource")))
            val model = rig.open()
            advanceUntilIdle()
            val before =
                model.state.value.rows
                    .single()
            assertEquals(MatchKind.Replacement, before.match?.kind)
            assertTrue(before.canInstall)
            assertTrue(!before.canMigrate)

            model.onEvent(MissingSourcesEvent.Install("old-id"))
            advanceUntilIdle()

            val after =
                model.state.value.rows
                    .single()
            assertTrue(after.replacementInstalled)
            assertTrue(after.canMigrate)
            assertTrue(!after.canInstall)

            model.onEvent(MissingSourcesEvent.Migrate("old-id"))
            advanceUntilIdle()

            val request = assertNotNull(model.state.value.migrate)
            assertEquals("new-id", request.targetId)
            assertEquals(setOf("old-id:m1", "old-id:m2"), request.titleKeys.toSet())
            model.onEvent(MissingSourcesEvent.MigrateHandled(request.id))
            assertNull(model.state.value.migrate)
        }

    @Test
    fun `a migration is not asked for before the replacement is installed`() =
        pageTest { rig ->
            rig.save("old-id", 1, label = "Hub Source")
            rig.catalog.listings["r1"] = Outcome.Success(listOf(testListing("new-id", "HubSource")))
            val model = rig.open()
            advanceUntilIdle()

            model.onEvent(MissingSourcesEvent.Migrate("old-id"))
            advanceUntilIdle()

            assertNull(model.state.value.migrate)
        }

    @Test
    fun `a refused install keeps its reason on the row`() =
        pageTest { rig ->
            rig.save("gone", 1)
            rig.catalog.listings["r1"] = Outcome.Success(listOf(testListing("gone", rating = SourceContentRating.Restricted)))
            val model = rig.open()
            advanceUntilIdle()

            model.onEvent(MissingSourcesEvent.Install("gone"))
            advanceUntilIdle()

            val row =
                model.state.value.rows
                    .single()
            assertEquals(MissingRowStatus.Failed, row.status)
            assertTrue(row.error.orEmpty().contains("Unlock restricted content"))
        }

    @Test
    fun `no saved repository means nothing to search and the page says so`() =
        pageTest(repos = emptyList()) { rig ->
            rig.save("gone", 1)
            val model = rig.open()
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(0, state.repoCount)
            assertEquals(listOf("gone"), state.rows.map { it.sourceId })
            assertTrue(rig.catalog.requested.isEmpty())
        }

    @Test
    fun `a repository that does not answer is counted and the others still count`() =
        pageTest(repos = listOf(SavedRepo("r1", "One"), SavedRepo("r2", "Two"))) { rig ->
            rig.save("gone", 1)
            rig.catalog.listings["r2"] = Outcome.Success(listOf(testListing("gone")))
            val model = rig.open()
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(2, state.repoCount)
            assertEquals(1, state.unreachable)
            assertEquals(
                "r2",
                state.rows
                    .single()
                    .match
                    ?.repoUrl,
            )
        }

    @Test
    fun `a library with every source installed has nothing missing and asks no repository`() =
        pageTest { rig ->
            rig.save("here", 2)
            val model = rig.open()
            advanceUntilIdle()

            assertTrue(
                model.state.value.rows
                    .isEmpty(),
            )
            assertTrue(rig.catalog.requested.isEmpty())
        }

    @Test
    fun `adding a repository and scanning again finds the source`() =
        pageTest(repos = emptyList()) { rig ->
            rig.save("gone", 1)
            val model = rig.open()
            advanceUntilIdle()
            assertNull(
                model.state.value.rows
                    .single()
                    .match,
            )

            rig.savedRepos.save(SavedRepo("r9", "New"))
            rig.catalog.listings["r9"] = Outcome.Success(listOf(testListing("gone")))
            model.onEvent(MissingSourcesEvent.Rescan)
            advanceUntilIdle()

            assertEquals(
                "r9",
                model.state.value.rows
                    .single()
                    .match
                    ?.repoUrl,
            )
        }
}
