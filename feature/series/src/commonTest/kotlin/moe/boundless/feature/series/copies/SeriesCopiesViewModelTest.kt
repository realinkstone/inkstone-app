package moe.boundless.feature.series.copies

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeCatalogStore
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLinkedSources
import moe.boundless.data.testing.FakeRateLaneStatuses
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesCopiesViewModelTest {
    private val here = SeriesRef("a", "1")

    private class Rig(
        scope: TestScope,
        request: SeriesCopiesRequest,
        sources: List<InstalledSource>,
        val store: FakeCatalogStore,
        val runtime: FakeSourceRuntime,
        val marks: FakeReadMarks,
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val viewModel: SeriesCopiesViewModel =
            ViewModelStore().host {
                SeriesCopiesViewModel(
                    request,
                    store,
                    runtime,
                    FakeInstalledSourceRepository(sources),
                    FakeContentAccess(ContentRules()),
                    FakeLinkedSources(),
                    marks,
                    FakeRateLaneStatuses(),
                    FakeClock(),
                    object : DispatcherProvider {
                        override val io = dispatcher
                        override val default = dispatcher
                        override val main = dispatcher
                    },
                )
            }

        val state: SeriesCopiesUiState get() = viewModel.state.value

        fun settle() = dispatcher.scheduler.advanceUntilIdle()

        fun send(event: SeriesCopiesEvent) {
            viewModel.onEvent(event)
            settle()
        }
    }

    private fun chapter(
        id: String,
        number: Double,
    ) = SourceChapter(id = id, name = "", number = number, timeEpochMillis = null, scanlator = null, volume = null)

    private fun client(
        runtime: FakeSourceRuntime,
        id: String,
        results: List<SourceManga> = emptyList(),
        chapters: List<SourceChapter> = emptyList(),
    ) = FakeSourceClient(id).also { client ->
        client.searchHandler = { Outcome.Success(SourceSearchPage(results, null)) }
        client.chaptersHandler = { Outcome.Success(chapters) }
        runtime.clients[id] = client
    }

    private fun run(
        sources: List<InstalledSource>,
        title: String = "Solo Leveling",
        novel: Boolean? = false,
        setup: suspend (FakeSourceRuntime, FakeCatalogStore) -> Unit,
        block: suspend Rig.() -> Unit,
    ) {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                val runtime = FakeSourceRuntime()
                val store = FakeCatalogStore()
                setup(runtime, store)
                val rig = Rig(this, SeriesCopiesRequest(here, title, novel), sources, store, runtime, FakeReadMarks())
                rig.settle()
                rig.block()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `copies the catalogue holds show at once without asking any source`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b", name = "Bee")),
            setup = { runtime, store ->
                store.record("a", listOf(testManga("1", "Solo Leveling")), SourceMedium.Comics)
                store.record("b", listOf(testManga("9", "solo leveling", chapterCount = 200)), SourceMedium.Comics)
                client(runtime, "b")
            },
        ) {
            val copy = state.copies.single()
            assertEquals(SeriesRef("b", "9"), copy.series)
            assertEquals("Bee", copy.sourceName)
            assertEquals(200, copy.chapterCount)
            assertTrue((runtime.clients.getValue("b") as FakeSourceClient).searches.isEmpty())
        }

    @Test
    fun `find keeps only the same book from other sources`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b"), testInstalled("c")),
            setup = { runtime, _ ->
                client(runtime, "a", listOf(testManga("1", "Solo Leveling")))
                client(runtime, "b", listOf(testManga("9", "Solo Leveling"), testManga("10", "Solo Leveling 2")))
                client(runtime, "c", listOf(testManga("7", "Solo Leveling Ragnarok")))
            },
        ) {
            send(SeriesCopiesEvent.Find)
            assertEquals(listOf(SeriesRef("b", "9")), state.copies.map { it.series })
            assertTrue(state.found)
            assertFalse(state.isFinding)
            assertTrue((runtime.clients.getValue("a") as FakeSourceClient).searches.isEmpty())
        }

    @Test
    fun `find writes every result it read to the catalogue`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = { runtime, _ ->
                client(runtime, "a", listOf(testManga("1", "Solo Leveling")))
                client(runtime, "b", listOf(testManga("9", "Solo Leveling"), testManga("10", "Solo Leveling 2")))
            },
        ) {
            send(SeriesCopiesEvent.Find)

            // Both titles of source b are kept, though only one is a copy of this one.
            assertEquals(setOf(SeriesRef("b", "9"), SeriesRef("b", "10")), store.all.map { it.series }.toSet())
        }

    @Test
    fun `a novel of the same name is not a copy of a comic`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = { _, store -> store.record("n", listOf(testManga("5", "Solo Leveling")), SourceMedium.Novel) },
        ) {
            assertTrue(state.copies.isEmpty())
            assertFalse(state.canMerge)
        }

    @Test
    fun `all sources merges chapters by number and marks extras from elsewhere`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = { runtime, store ->
                store.record("b", listOf(testManga("9", "Solo Leveling")), SourceMedium.Comics)
                client(runtime, "a", chapters = listOf(chapter("a2", 2.0), chapter("a1", 1.0)))
                client(runtime, "b", chapters = listOf(chapter("b3", 3.0), chapter("b2", 2.0), chapter("b1", 1.0)))
            },
        ) {
            send(SeriesCopiesEvent.SetScope(ChapterScope.AllSources))
            assertEquals(listOf("b3", "a2", "a1"), state.rows.map { it.chapter.chapterId })
            assertTrue(state.rows.first().elsewhere)
            assertEquals(1, state.extraChapters)
            assertEquals(listOf("b"), state.rows[1].alsoOn)
            assertEquals(0, state.loadingLists)
        }

    @Test
    fun `a chapter read on another source shows as read`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = { runtime, store ->
                store.record("b", listOf(testManga("9", "Solo Leveling")), SourceMedium.Comics)
                client(runtime, "a", chapters = listOf(chapter("a1", 1.0)))
                client(runtime, "b", chapters = listOf(chapter("b1", 1.0)))
            },
        ) {
            marks.set(SeriesRef("b", "9"), ReadState(readChapterIds = setOf("b1")))
            send(SeriesCopiesEvent.SetScope(ChapterScope.AllSources))
            assertTrue(state.rows.single().read)
        }

    @Test
    fun `opening a row opens the chapter of that source`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = { runtime, store ->
                store.record("b", listOf(testManga("9", "Solo Leveling")), SourceMedium.Comics)
                client(runtime, "a", chapters = emptyList())
                client(runtime, "b", chapters = listOf(chapter("b1", 1.0)))
            },
        ) {
            send(SeriesCopiesEvent.SetScope(ChapterScope.AllSources))
            send(SeriesCopiesEvent.OpenRow(state.rows.single()))
            val open = assertIs<SeriesCopiesDestination.OpenChapter>(state.navRequest?.destination)
            assertEquals(SeriesRef("b", "9"), open.chapter.series)
        }
}
