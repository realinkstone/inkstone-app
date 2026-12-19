@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.migration

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.MigrationStatus
import moe.boundless.data.testing.FakeCustomCovers
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryMigration
import moe.boundless.data.testing.FakeMigrationPreferences
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The migration page over fakes: the search, the three lists, the choices, and the move. */
class MigrationViewModelTest {
    private class Rig(
        scope: TestScope,
        options: MigrationOptions = MigrationOptions(),
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val library = FakeLibrary()
        val migration = FakeLibraryMigration()
        val runtime = FakeSourceRuntime()
        val target = FakeSourceClient("new")
        val old = FakeSourceClient("old")
        val installed = FakeInstalledSourceRepository(listOf(testInstalled("old"), testInstalled("new", name = "New Source")))
        val preferences = FakeMigrationPreferences(options)
        val covers = FakeCustomCovers()

        init {
            runtime.clients["new"] = target
            runtime.clients["old"] = old
        }

        suspend fun save(vararg ids: String) {
            for (id in ids) library.add(testNewEntry(id, sourceId = "old", title = "Title $id"))
        }

        fun open(vararg ids: String): MigrationViewModel =
            MigrationViewModel(
                titleKeys = ids.map { "old:$it" },
                targetId = "new",
                runtime = runtime,
                migration = migration,
                pages = library,
                installed = installed,
                preferences = preferences,
                errorLog = NoErrorLog,
                dispatchers = TestDispatcherProvider(dispatcher),
                covers = covers,
            )
    }

    private fun migrationTest(
        options: MigrationOptions = MigrationOptions(),
        block: suspend TestScope.(Rig) -> Unit,
    ) = runTest {
        val rig = Rig(this, options)
        Dispatchers.setMain(rig.dispatcher)
        try {
            block(rig)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun page(vararg titles: String): Outcome<SourceSearchPage> =
        Outcome.Success(SourceSearchPage(titles.mapIndexed { i, t -> testManga(mangaId = "n$i-$t", title = t) }, null))

    @Test
    fun `an exact title is found and starts included`() =
        migrationTest { rig ->
            rig.save("a")
            rig.target.searchHandler = { page("Title a") }

            val model = rig.open("a")
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(MigrationPhase.Finished, state.phase)
            assertEquals(MigrationStatus.Found, state.rows.single().status)
            assertTrue(state.rows.single().included)
            assertEquals("New Source", state.targetName)
            assertEquals(1, state.includedCount)
        }

    @Test
    fun `a weaker match waits for review and nothing is not found`() =
        migrationTest { rig ->
            rig.save("a", "b")
            rig.target.searchHandler = { query -> if (query.title == "Title a") page("Title a") else page("Unrelated Words") }

            val model = rig.open("a", "b")
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(listOf(MigrationStatus.Found, MigrationStatus.NotFound), state.rows.map { it.status }.sortedBy { it.ordinal })
            assertEquals(0, state.review.size)
            assertEquals(1, state.notFound.size)
            assertFalse(state.notFound.single().included)
        }

    @Test
    fun `a review row is included only when the reader says so`() =
        migrationTest { rig ->
            rig.save("a")
            rig.target.searchHandler = { page("Title a Special") }

            val model = rig.open("a")
            advanceUntilIdle()

            val row =
                model.state.value.rows
                    .single()
            assertEquals(MigrationStatus.Review, row.status)
            assertFalse(row.included)
            model.onEvent(MigrationEvent.Toggle(row.key))
            assertTrue(
                model.state.value.rows
                    .single()
                    .included,
            )
            model.onEvent(MigrationEvent.Dismiss(row.key))
            assertEquals(0, model.state.value.rows.size)
        }

    @Test
    fun `deep search retries a title that was not found with a shorter name`() =
        migrationTest(MigrationOptions(deepSearch = true)) { rig ->
            rig.library.add(testNewEntry("a", sourceId = "old", title = "The Great Mage: Return of the Hero"))
            rig.target.searchHandler = { query -> if (query.title == "The Great Mage") page("The Great Mage") else page("Nothing Alike") }

            val model = rig.open("a")
            advanceUntilIdle()

            val row =
                model.state.value.rows
                    .single()
            assertEquals("The Great Mage", row.deepQuery)
            assertTrue(row.status != MigrationStatus.NotFound)
            assertTrue(rig.target.searches.size >= 2)
        }

    @Test
    fun `a target that cannot be opened fails the page and searches nothing`() =
        migrationTest { rig ->
            rig.save("a")
            rig.runtime.loadFailures["new"] = AppError.Network("offline")

            val model = rig.open("a")
            advanceUntilIdle()

            assertEquals(MigrationPhase.Failed, model.state.value.phase)
            assertEquals("offline", model.state.value.error)
            assertEquals(0, rig.target.searches.size)
        }

    @Test
    fun `move sends every included title to the target and reports what it carried`() =
        migrationTest { rig ->
            rig.save("a", "b")
            rig.target.searchHandler = { query -> page(query.title.orEmpty()) }
            rig.target.chaptersHandler = { Outcome.Success(listOf(SourceChapter("c1", "One", 1.0, null, null, null))) }
            val model = rig.open("a", "b")
            advanceUntilIdle()
            model.onEvent(MigrationEvent.Dismiss("old:b"))

            model.onEvent(MigrationEvent.Move)
            advanceUntilIdle()

            assertEquals(listOf(SeriesRef("old", "a")), rig.migration.moves.map { it.old })
            assertEquals(
                "New Source",
                rig.migration.moves
                    .single()
                    .targetLabel,
            )
            assertEquals(MigrationPhase.Done, model.state.value.phase)
            assertEquals("Moved 1 title to New Source. Marked 2 chapters read.", model.state.value.summary)
        }

    @Test
    fun `move is ignored while rows are still searching and a second move after done does nothing`() =
        migrationTest { rig ->
            rig.save("a", "b")
            val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
            rig.target.searchHandler = { query ->
                if (query.title == "Title b") gate.await()
                page(query.title.orEmpty())
            }
            val model = rig.open("a", "b")
            runCurrent()

            model.onEvent(MigrationEvent.Move)
            runCurrent()

            assertEquals(MigrationPhase.Searching, model.state.value.phase)
            assertTrue(rig.migration.moves.isEmpty())

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(MigrationPhase.Finished, model.state.value.phase)
            model.onEvent(MigrationEvent.Move)
            advanceUntilIdle()
            model.onEvent(MigrationEvent.Move)
            advanceUntilIdle()

            assertEquals(2, rig.migration.moves.size)
            assertEquals(MigrationPhase.Done, model.state.value.phase)
        }

    @Test
    fun `a move carries the cover the reader picked to the new title`() =
        migrationTest { rig ->
            rig.save("a", "b")
            rig.covers.current.value = mapOf("old:a" to "file:///covers/a.jpg")
            rig.target.searchHandler = { query -> page(query.title.orEmpty()) }
            val model = rig.open("a", "b")
            advanceUntilIdle()

            model.onEvent(MigrationEvent.Move)
            advanceUntilIdle()

            val moved = rig.migration.moves.map { it.target }
            assertEquals(2, moved.size)
            val withCover = rig.covers.current.value
            assertEquals("file:///covers/a.jpg", withCover["old:a"])
            assertEquals(1, withCover.keys.count { it != "old:a" })
            assertTrue(withCover.keys.any { key -> moved.any { "${it.sourceId}:${it.mangaId}" == key } })
        }

    @Test
    fun `a move leaves the cover behind when the option is off`() =
        migrationTest(MigrationOptions(carryCustomCover = false)) { rig ->
            rig.save("a")
            rig.covers.current.value = mapOf("old:a" to "file:///covers/a.jpg")
            rig.target.searchHandler = { query -> page(query.title.orEmpty()) }
            val model = rig.open("a")
            advanceUntilIdle()

            model.onEvent(MigrationEvent.Move)
            advanceUntilIdle()

            assertEquals(setOf("old:a"), rig.covers.current.value.keys)
        }

    @Test
    fun `a move needs the new chapter list only when something is carried`() =
        migrationTest(MigrationOptions(carryReadProgress = false, carryHistory = false, carryTrackerLinks = false)) { rig ->
            rig.save("a")
            rig.target.searchHandler = { query -> page(query.title.orEmpty()) }
            val model = rig.open("a")
            advanceUntilIdle()

            model.onEvent(MigrationEvent.Move)
            advanceUntilIdle()

            assertEquals(0, rig.target.chaptersCalls.size)
            assertEquals(1, rig.migration.moves.size)
        }

    @Test
    fun `the sheet offers every enabled source and puts a same named one first`() =
        migrationTest { rig ->
            rig.library.add(testNewEntry("a", sourceId = "old", title = "Title a"))
            rig.installed.add(testInstalled("asurascans", name = "Asura Scans"))
            rig.library.add(testNewEntry("b", sourceId = "other", title = "Title b").copy(sourceLabel = "AsuraScans"))
            val setup =
                MigrationSetupViewModel(
                    listOf("other:b"),
                    rig.library,
                    rig.installed,
                    rig.preferences,
                    TestDispatcherProvider(rig.dispatcher),
                )
            advanceUntilIdle()

            val targets = setup.state.value.targets
            assertEquals("asurascans", targets.first().id)
            assertTrue(targets.first().suggested)
            assertEquals(1, targets.count { it.suggested })

            setup.onEvent(MigrationSetupEvent.SetDeepSearch(true))
            advanceUntilIdle()
            assertTrue(setup.state.value.options.deepSearch)

            assertTrue(setup.state.value.options.carryCustomCover)
            setup.onEvent(MigrationSetupEvent.SetCarryCustomCover(false))
            advanceUntilIdle()
            assertFalse(setup.state.value.options.carryCustomCover)
        }
}
