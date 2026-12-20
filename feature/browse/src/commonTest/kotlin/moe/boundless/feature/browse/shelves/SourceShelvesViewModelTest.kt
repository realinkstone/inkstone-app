package moe.boundless.feature.browse.shelves

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

@OptIn(ExperimentalCoroutinesApi::class)
class SourceShelvesViewModelTest {
    private class Rig(
        scope: TestScope,
        sources: List<InstalledSource>,
        rules: ContentRules = ContentRules(),
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val installed = FakeInstalledSourceRepository(sources)
        val runtime = FakeSourceRuntime()
        val content = FakeContentAccess(rules)
        private val store = ViewModelStore()
        val viewModel: SourceShelvesViewModel =
            store.host {
                SourceShelvesViewModel(
                    runtime,
                    installed,
                    content,
                    object : DispatcherProvider {
                        override val io = dispatcher
                        override val default = dispatcher
                        override val main = dispatcher
                    },
                )
            }

        val state: SourceShelvesUiState get() = viewModel.state.value

        fun settle() = dispatcher.scheduler.advanceUntilIdle()

        fun send(event: SourceShelvesEvent) {
            viewModel.onEvent(event)
            settle()
        }

        fun phase(id: String): ShelfPhase = state.shelves.first { it.source.id == id }.phase

        fun serve(
            id: String,
            feeds: List<SourceFeed> = emptyList(),
            titles: List<moe.boundless.core.model.SourceManga> = emptyList(),
        ): FakeSourceClient =
            FakeSourceClient(id, feeds).also { client ->
                client.searchHandler = { Outcome.Success(SourceSearchPage(titles, null)) }
                runtime.clients[id] = client
            }
    }

    private fun runShelves(
        sources: List<InstalledSource>,
        rules: ContentRules = ContentRules(),
        block: suspend Rig.() -> Unit,
    ) {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                val rig = Rig(this, sources, rules)
                rig.settle()
                rig.block()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `every enabled source has a shelf in the readers order and none is asked until it is shown`() =
        runShelves(sources = listOf(testInstalled("a"), testInstalled("b", enabled = false), testInstalled("c"))) {
            serve("a")
            serve("c")

            assertTrue(state.isLoaded)
            assertEquals(listOf("a", "c"), state.shelves.map { it.source.id })
            assertTrue(state.shelves.all { it.phase == ShelfPhase.Waiting })
            assertTrue(runtime.requested.isEmpty(), "a shelf nobody scrolled to is never asked")
        }

    @Test
    fun `showing a shelf asks the lead feed of its source and fills the shelf`() =
        runShelves(sources = listOf(testInstalled("a"))) {
            val client =
                serve(
                    "a",
                    feeds = listOf(SourceFeed("recent", "Latest"), SourceFeed("trend", "Trending")),
                    titles = listOf(testManga("t1", chapterCount = 12), testManga("t2")),
                )

            send(SourceShelvesEvent.Show("a"))

            assertEquals("trend", client.searches.single().feed)
            val shelf = state.shelves.single()
            assertEquals("Trending", shelf.feedName)
            val ready = assertIs<ShelfPhase.Ready>(shelf.phase)
            assertEquals(listOf("t1", "t2"), ready.items.map { it.mangaId })
            assertEquals(12, ready.items.first().chapterCount)
        }

    @Test
    fun `a shelf is asked once however often it comes into view`() =
        runShelves(sources = listOf(testInstalled("a"))) {
            val client = serve("a", titles = listOf(testManga("t1")))

            send(SourceShelvesEvent.Show("a"))
            send(SourceShelvesEvent.Show("a"))
            send(SourceShelvesEvent.Show("a"))

            assertEquals(1, client.searches.size)
        }

    @Test
    fun `a source that fails costs only its own shelf and retry asks it again`() =
        runShelves(sources = listOf(testInstalled("a"), testInstalled("b"))) {
            serve("a", titles = listOf(testManga("t1")))
            runtime.loadFailures["b"] = AppError.Network("offline")

            send(SourceShelvesEvent.Show("a"))
            send(SourceShelvesEvent.Show("b"))

            assertIs<ShelfPhase.Ready>(phase("a"))
            assertIs<ShelfPhase.Failed>(phase("b"))

            runtime.loadFailures.clear()
            serve("b", titles = listOf(testManga("b1")))
            send(SourceShelvesEvent.Retry("b"))

            assertEquals(listOf("b1"), assertIs<ShelfPhase.Ready>(phase("b")).items.map { it.mangaId })
        }

    @Test
    fun `a source that answers with nothing has an empty shelf`() =
        runShelves(sources = listOf(testInstalled("a"))) {
            serve("a")

            send(SourceShelvesEvent.Show("a"))

            assertEquals(ShelfPhase.Empty, phase("a"))
        }

    @Test
    fun `a restricted source is locked and never asked while restricted content is locked`() =
        runShelves(
            sources = listOf(testInstalled("r", rating = SourceContentRating.Restricted)),
            // Inkstone opens restricted content by default, so the lock is built on purpose.
            rules = ContentRules(ContentSettings(unrestrictedUnlocked = false)),
        ) {
            val client = serve("r", titles = listOf(testManga("t1")))

            send(SourceShelvesEvent.Show("r"))

            assertEquals(ShelfPhase.Locked, phase("r"))
            assertTrue(client.searches.isEmpty())
        }

    @Test
    fun `hidden titles are left out and mature ones are blurred until tapped`() =
        runShelves(
            sources = listOf(testInstalled("a")),
            rules = ContentRules(signedIn = true),
        ) {
            serve(
                "a",
                titles =
                    listOf(
                        testManga("plain"),
                        testManga("mature", contentRating = ContentRating.Mature),
                        testManga("restricted", contentRating = ContentRating.Restricted),
                    ),
            )

            send(SourceShelvesEvent.Show("a"))

            val items = assertIs<ShelfPhase.Ready>(phase("a")).items
            assertEquals(listOf("plain", "mature"), items.map { it.mangaId })
            assertEquals(listOf(false, true), items.map { it.coverBlurred })

            send(SourceShelvesEvent.Reveal("a", "mature"))

            assertEquals(listOf(false, false), assertIs<ShelfPhase.Ready>(phase("a")).items.map { it.coverBlurred })
        }

    @Test
    fun `at most three shelves are asked at once`() =
        runShelves(sources = List(6) { testInstalled("s$it") }) {
            val gate = CompletableDeferred<Unit>()
            var inFlight = 0
            var peak = 0
            for (id in state.shelves.map { it.source.id }) {
                val client = serve(id, titles = listOf(testManga("t")))
                client.searchHandler = {
                    inFlight += 1
                    peak = maxOf(peak, inFlight)
                    gate.await()
                    inFlight -= 1
                    Outcome.Success(SourceSearchPage(listOf(testManga("t")), null))
                }
            }

            for (id in state.shelves.map { it.source.id }) viewModel.onEvent(SourceShelvesEvent.Show(id))
            settle()
            assertEquals(3, peak)

            gate.complete(Unit)
            settle()

            assertTrue(state.shelves.all { it.phase is ShelfPhase.Ready })
        }

    @Test
    fun `refresh asks the shelves that were shown again`() =
        runShelves(sources = listOf(testInstalled("a"), testInstalled("b"))) {
            val a = serve("a", titles = listOf(testManga("t1")))
            val b = serve("b", titles = listOf(testManga("t1")))
            send(SourceShelvesEvent.Show("a"))

            send(SourceShelvesEvent.Refresh)

            assertEquals(2, a.searches.size)
            assertTrue(b.searches.isEmpty(), "a shelf that was never shown stays unasked")
        }
}
