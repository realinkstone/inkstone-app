@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.duplicates

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.duplicates.DuplicateCandidate
import moe.boundless.core.model.library.duplicates.TitleWeight
import moe.boundless.data.testing.FakeDuplicateMerger
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Merge Duplicates page over fakes: the groups it lists, the switches, the merge, and the undo. */
class MergeDuplicatesViewModelTest {
    private fun title(
        source: String,
        id: String,
        name: String = "Solo Leveling",
        reads: Int = 0,
    ) = DuplicateCandidate(
        series = SeriesRef(source, id),
        sourceLabel = source.replaceFirstChar { it.uppercase() },
        title = name,
        novel = null,
        local = source == "local",
        addedAtEpochMillis = 1_000L,
        pinned = false,
        weight = TitleWeight(reads = reads, installed = true),
    )

    private fun twoBooks() =
        listOf(
            title("one", "a"),
            title("two", "b"),
            title("one", "c", name = "Tower of God"),
            title("two", "d", name = "Tower of God"),
        )

    private class Rig(
        scope: TestScope,
        titles: List<DuplicateCandidate>,
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val merger = FakeDuplicateMerger(titles)
        val library = FakeLibrary()
        val installed = FakeInstalledSourceRepository(listOf(testInstalled("one"), testInstalled("two")))

        suspend fun save(vararg ids: Pair<String, String>) {
            for ((source, id) in ids) library.add(testNewEntry(id, sourceId = source, title = "Solo Leveling"))
        }

        fun open() =
            MergeDuplicatesViewModel(
                merger = merger,
                pages = library,
                installed = installed,
                dispatchers = TestDispatcherProvider(dispatcher),
            )
    }

    private fun pageTest(
        titles: List<DuplicateCandidate>,
        block: suspend TestScope.(Rig) -> Unit,
    ) = runTest {
        val rig = Rig(this, titles)
        Dispatchers.setMain(rig.dispatcher)
        try {
            block(rig)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `the page lists each book held twice with the title it keeps`() =
        pageTest(listOf(title("one", "a", reads = 5), title("two", "b"), title("one", "z", name = "Other Book"))) { rig ->
            rig.save("one" to "a", "two" to "b")
            val model = rig.open()
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(MergeDuplicatesPhase.Ready, state.phase)
            val group = state.groups.single()
            assertEquals("one:a", group.keeper.key)
            assertEquals(listOf("two:b"), group.others.map { it.key })
            assertEquals(1, state.groupsToMerge)
            assertEquals(1, state.titlesToMerge)
        }

    @Test
    fun `covers and read counts come from the library rows`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            rig.save("one" to "a", "two" to "b")
            val model = rig.open()
            advanceUntilIdle()

            val keeper =
                model.state.value.groups
                    .single()
                    .keeper
            assertEquals("https://cdn.example.com/a.jpg", keeper.coverUrl)
        }

    @Test
    fun `a library with no duplicates is ready and empty`() =
        pageTest(listOf(title("one", "a"), title("two", "b", name = "Another"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()

            assertEquals(MergeDuplicatesPhase.Ready, model.state.value.phase)
            assertTrue(
                model.state.value.groups
                    .isEmpty(),
            )
        }

    @Test
    fun `the installed sources are handed to the comparison`() =
        pageTest(listOf(title("one", "a"))) { rig ->
            rig.open()
            advanceUntilIdle()

            assertEquals(setOf("one", "two"), rig.merger.installedSeen.single())
        }

    @Test
    fun `a group switched off is not merged`() =
        pageTest(twoBooks()) { rig ->
            val model = rig.open()
            advanceUntilIdle()
            val off =
                model.state.value.groups
                    .first()
                    .key

            model.onEvent(MergeDuplicatesEvent.ToggleGroup(off))
            assertEquals(1, model.state.value.groupsToMerge)
            model.onEvent(MergeDuplicatesEvent.Merge)
            advanceUntilIdle()

            assertEquals(
                1,
                rig.merger.requests
                    .single()
                    .size,
            )
            assertEquals(1, model.state.value.groups.size)
        }

    @Test
    fun `a title kept out of its group stays a card of its own`() =
        pageTest(listOf(title("one", "a"), title("two", "b"), title("three", "c"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()

            model.onEvent(MergeDuplicatesEvent.ToggleTitle("three:c"))
            assertEquals(1, model.state.value.titlesToMerge)
            model.onEvent(MergeDuplicatesEvent.Merge)
            advanceUntilIdle()

            val request =
                rig.merger.requests
                    .single()
                    .single()
            assertEquals(listOf(SeriesRef("two", "b")), request.losers)
        }

    @Test
    fun `turning every title of a group off leaves nothing to merge`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()

            model.onEvent(MergeDuplicatesEvent.ToggleTitle("two:b"))
            model.onEvent(MergeDuplicatesEvent.Merge)
            advanceUntilIdle()

            assertTrue(rig.merger.requests.isEmpty())
            assertEquals(0, model.state.value.groupsToMerge)
        }

    @Test
    fun `select all and none switch every group`() =
        pageTest(twoBooks()) { rig ->
            val model = rig.open()
            advanceUntilIdle()

            model.onEvent(MergeDuplicatesEvent.SetAll(false))
            assertEquals(0, model.state.value.groupsToMerge)
            model.onEvent(MergeDuplicatesEvent.SetAll(true))
            assertEquals(2, model.state.value.groupsToMerge)
        }

    @Test
    fun `a merge reports what it did and offers the undo`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()
            assertNull(model.state.value.undoable)

            model.onEvent(MergeDuplicatesEvent.Merge)
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(MergeDuplicatesPhase.Ready, state.phase)
            assertEquals(1, state.merged?.titles)
            assertNotNull(state.undoable)
            assertTrue(state.groups.isEmpty())
        }

    @Test
    fun `an undo brings the titles back and lists them again`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()
            model.onEvent(MergeDuplicatesEvent.Merge)
            advanceUntilIdle()

            model.onEvent(MergeDuplicatesEvent.Undo)
            advanceUntilIdle()

            val state = model.state.value
            assertEquals(1, state.restored)
            assertNull(state.merged)
            assertNull(state.undoable)
            assertEquals(1, state.groups.size)
        }

    @Test
    fun `an undo with nothing held does nothing`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()

            model.onEvent(MergeDuplicatesEvent.Undo)
            advanceUntilIdle()

            assertNull(model.state.value.restored)
            assertEquals(1, model.state.value.groups.size)
        }

    @Test
    fun `a refusal shows its reason and a rescan recovers`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            rig.merger.failure = AppError.Storage("disk is full")
            val model = rig.open()
            advanceUntilIdle()

            assertEquals(MergeDuplicatesPhase.Failed, model.state.value.phase)
            assertEquals("disk is full", model.state.value.error)

            rig.merger.failure = null
            model.onEvent(MergeDuplicatesEvent.Rescan)
            advanceUntilIdle()

            assertEquals(MergeDuplicatesPhase.Ready, model.state.value.phase)
            assertNull(model.state.value.error)
        }

    @Test
    fun `a failed merge shows its reason and keeps the groups to try again`() =
        pageTest(listOf(title("one", "a"), title("two", "b"))) { rig ->
            val model = rig.open()
            advanceUntilIdle()
            rig.merger.failure = AppError.Storage("disk is full")

            model.onEvent(MergeDuplicatesEvent.Merge)
            advanceUntilIdle()

            assertEquals(MergeDuplicatesPhase.Failed, model.state.value.phase)
            assertEquals(1, model.state.value.groups.size)
        }
}
