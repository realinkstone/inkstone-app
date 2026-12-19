package moe.boundless.feature.series.sources

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLinkedSources
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.series.host
import moe.boundless.feature.series.runScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Sources sheet: which sources a title has, switching between them, unlinking, and binding another source's copy by a search. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeriesSourcesViewModelTest {
    private val owner = SeriesRef("one", "a")
    private val copy = SeriesRef("two", "b")

    private class Rig(
        val viewModel: SeriesSourcesViewModel,
        val library: FakeLibrary,
        val linked: FakeLinkedSources,
        val twoClient: FakeSourceClient,
        val settle: () -> Unit,
        val store: ViewModelStore,
    ) {
        val state: SourcesUiState get() = viewModel.state.value

        fun send(event: SourcesEvent) {
            viewModel.onEvent(event)
            settle()
        }
    }

    private fun rigTest(
        series: SeriesRef = owner,
        sources: List<InstalledSource> =
            listOf(
                testInstalled(id = "one", name = "One"),
                testInstalled(id = "two", name = "Two"),
                testInstalled(id = "three", name = "Three"),
            ),
        block: suspend Rig.() -> Unit,
    ) = runScreenTest { dispatcher ->
        val library = FakeLibrary()
        library.seed(testNewEntry("a", sourceId = "one", title = "Solo Leveling").copy(sourceLabel = "One"))
        val linked = FakeLinkedSources(library)
        val runtime = FakeSourceRuntime()
        val twoClient = FakeSourceClient(sourceId = "two")
        runtime.clients["two"] = twoClient
        val store = ViewModelStore()
        val viewModel =
            store.host {
                SeriesSourcesViewModel(series, linked, FakeInstalledSourceRepository(sources), runtime, FakeContentAccess())
            }
        val rig = Rig(viewModel, library, linked, twoClient, { dispatcher.scheduler.advanceUntilIdle() }, store)
        rig.settle()
        try {
            rig.block()
        } finally {
            store.clear()
        }
    }

    @Test
    fun `a title that is not saved has no sources`() =
        rigTest(series = SeriesRef("one", "nope")) {
            assertTrue(state.isLoaded)
            assertNull(state.owner)
            assertFalse(state.isAvailable)
            assertTrue(state.pills.isEmpty())
        }

    @Test
    fun `a saved title lists its own source first and then the copies in the order linked`() =
        rigTest {
            linked.add(owner, LinkedSource(copy, "Two"))
            linked.add(owner, LinkedSource(SeriesRef("three", "c"), "Three"))
            settle()

            assertEquals(listOf("One", "Two", "Three"), state.pills.map { it.label })
            assertEquals(listOf(true, false, false), state.pills.map { it.isOwner })
            assertEquals(listOf(true, false, false), state.pills.map { it.isCurrent })
            assertEquals(2, state.linkedCount)
        }

    @Test
    fun `a page opened on a linked copy shows the same sources with that copy current`() =
        rigTest(series = copy) {
            linked.add(owner, LinkedSource(copy, "Two"))
            settle()

            assertEquals(owner, state.owner)
            assertEquals(listOf(false, true), state.pills.map { it.isCurrent })
        }

    @Test
    fun `tapping another source asks to open its page and tapping the open one does nothing`() =
        rigTest {
            linked.add(owner, LinkedSource(copy, "Two"))
            settle()

            send(SourcesEvent.OpenSource(owner))
            assertNull(state.navRequest)

            send(SourcesEvent.OpenSource(copy))
            val request = assertNotNull(state.navRequest)
            assertEquals(SeriesSourcesDestination.OpenSeries(copy), request.destination)

            send(SourcesEvent.NavHandled(request.id))
            assertNull(state.navRequest)
        }

    @Test
    fun `a source that is no longer installed says so instead of opening`() =
        rigTest(sources = listOf(testInstalled(id = "one", name = "One"))) {
            linked.add(owner, LinkedSource(copy, "Two"))
            settle()

            send(SourcesEvent.OpenSource(copy))

            assertNull(state.navRequest)
            assertEquals("Two is no longer installed.", state.message?.text)
            assertEquals(listOf(true, false), state.pills.map { it.isAvailable })
        }

    @Test
    fun `unlinking asks first and removes only the link`() =
        rigTest {
            linked.add(owner, LinkedSource(copy, "Two"))
            settle()

            send(SourcesEvent.AskUnlink(copy))
            assertEquals(copy, state.unlinking?.series)
            send(SourcesEvent.CancelUnlink)
            assertNull(state.unlinking)
            assertEquals(2, state.pills.size)

            send(SourcesEvent.AskUnlink(copy))
            send(SourcesEvent.ConfirmUnlink)

            assertEquals(listOf("One"), state.pills.map { it.label })
            assertNotNull(library.get(owner))
        }

    @Test
    fun `the source a title was saved from cannot be unlinked`() =
        rigTest {
            send(SourcesEvent.AskUnlink(owner))

            assertNull(state.unlinking)
        }

    @Test
    fun `the link sheet offers the installed sources that are not bound yet and starts with the title`() =
        rigTest {
            send(SourcesEvent.StartLink("Solo Leveling"))

            val link = assertNotNull(state.link)
            assertEquals(listOf("Three", "Two"), link.candidates.map { it.name })
            assertEquals("Solo Leveling", link.query)
            assertNull(link.selected)
            assertFalse(link.canSearch)
        }

    @Test
    fun `the only candidate is chosen for the reader`() =
        rigTest(sources = listOf(testInstalled(id = "one", name = "One"), testInstalled(id = "two", name = "Two"))) {
            send(SourcesEvent.StartLink("Solo Leveling"))

            assertEquals("two", state.link?.selected)
            assertTrue(state.link?.canSearch == true)
        }

    @Test
    fun `a search lists the source's results and tapping one binds it`() =
        rigTest {
            twoClient.searchHandler = {
                Outcome.Success(
                    SourceSearchPage(
                        results =
                            listOf(
                                testManga("b", title = "Solo Leveling", image = "https://cdn.example.com/b.jpg"),
                                testManga("z", title = "Other"),
                            ),
                        metadata = null,
                    ),
                )
            }
            send(SourcesEvent.StartLink("Solo Leveling"))
            send(SourcesEvent.SelectCandidate("two"))
            send(SourcesEvent.Search)

            val link = assertNotNull(state.link)
            assertTrue(link.searched)
            assertEquals(listOf("Solo Leveling", "Other"), link.results.map { it.title })
            assertEquals(
                "https://cdn.example.com/b.jpg",
                link.results
                    .first()
                    .cover
                    ?.url,
            )

            send(SourcesEvent.LinkResultTapped(copy))

            assertNull(state.link)
            assertEquals(listOf(LinkedSource(copy, "Two")), linked.observe(owner).first())
            assertEquals(listOf("One", "Two"), state.pills.map { it.label })
        }

    @Test
    fun `a search that fails leaves the sheet open with the reason`() =
        rigTest {
            twoClient.searchHandler = { Outcome.Failure(AppError.Network("The source did not answer.")) }
            send(SourcesEvent.StartLink("Solo Leveling"))
            send(SourcesEvent.SelectCandidate("two"))
            send(SourcesEvent.Search)

            val link = assertNotNull(state.link)
            assertEquals("The source did not answer.", link.error)
            assertFalse(link.isSearching)
            assertTrue(link.results.isEmpty())
        }

    @Test
    fun `choosing another source clears the earlier results`() =
        rigTest {
            twoClient.searchHandler = { Outcome.Success(SourceSearchPage(listOf(testManga("b", title = "Solo Leveling")), null)) }
            send(SourcesEvent.StartLink("Solo Leveling"))
            send(SourcesEvent.SelectCandidate("two"))
            send(SourcesEvent.Search)
            assertEquals(1, state.link?.results?.size)

            send(SourcesEvent.SelectCandidate("three"))

            assertTrue(state.link?.results?.isEmpty() == true)
            assertFalse(state.link?.searched == true)
        }

    @Test
    fun `closing the link sheet drops the search`() =
        rigTest {
            send(SourcesEvent.StartLink("Solo Leveling"))
            send(SourcesEvent.CancelLink)

            assertNull(state.link)
        }
}
