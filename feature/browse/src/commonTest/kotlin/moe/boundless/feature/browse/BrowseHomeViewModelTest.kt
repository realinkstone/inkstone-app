package moe.boundless.feature.browse

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
private class HomeFixture(
    val installed: InstalledSourceRepository,
    val content: FakeContentAccess,
    private val dispatcher: TestDispatcher,
) {
    val defaultLane = CountingDispatcher(dispatcher.scheduler)
    val tracer = RecordingTracer()
    private val store = ViewModelStore()
    val viewModel: BrowseHomeViewModel =
        store.host { BrowseHomeViewModel(installed, content, tracer, TestLanes(dispatcher, defaultLane)) }

    val state: BrowseHomeUiState get() = viewModel.state.value

    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    fun send(event: BrowseHomeEvent) {
        viewModel.onEvent(event)
        settle()
    }

    fun leave() = store.clear()

    val listedIds: List<String> get() = state.sources.map { it.id }
}

private fun runHomeTest(
    sources: List<InstalledSource> = emptyList(),
    rules: ContentRules = ContentRules(),
    repository: ((FakeInstalledSourceRepository) -> InstalledSourceRepository)? = null,
    settle: Boolean = true,
    block: suspend HomeFixture.(FakeInstalledSourceRepository) -> Unit,
) = runScreenTest { dispatcher ->
    val fake = FakeInstalledSourceRepository(sources)
    val fixture = HomeFixture(repository?.invoke(fake) ?: fake, FakeContentAccess(rules), dispatcher)
    try {
        if (settle) fixture.settle()
        fixture.block(fake)
    } finally {
        fixture.leave()
    }
}

// Inkstone opens restricted content by default, so the lock is only built on purpose here.
private val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))

class BrowseHomeViewModelTest {
    @Test
    fun `the tab is not loaded until the installed list was read`() =
        runHomeTest(sources = listOf(testInstalled("a")), settle = false) {
            assertFalse(state.isLoaded)
            assertTrue(state.sources.isEmpty())

            settle()

            assertTrue(state.isLoaded)
            assertEquals(listOf("a"), listedIds)
        }

    @Test
    fun `no source installed is loaded and empty`() =
        runHomeTest {
            assertTrue(state.isLoaded)
            assertTrue(state.sources.isEmpty())
        }

    @Test
    fun `sources are listed in the order of the installed list with pinned first`() =
        runHomeTest(sources = listOf(testInstalled("a"), testInstalled("b", pinned = true), testInstalled("c"))) {
            assertEquals(listOf("b", "a", "c"), listedIds)
        }

    @Test
    fun `a source the reader switched off is left out`() =
        runHomeTest(sources = listOf(testInstalled("a"), testInstalled("b", enabled = false), testInstalled("c"))) {
            assertEquals(listOf("a", "c"), listedIds)
        }

    @Test
    fun `a tile carries the details of its source`() =
        runHomeTest(
            sources =
                listOf(
                    testInstalled(
                        "a",
                        name = "Alpha",
                        medium = SourceMedium.Both,
                        pinned = true,
                        ratingOverride = SourceContentRating.Mature,
                    ).copy(language = "ja", iconUrl = "https://cdn.example.com/a.png"),
                ),
        ) {
            assertEquals(
                BrowseSourceItem(
                    id = "a",
                    name = "Alpha",
                    language = "ja",
                    medium = SourceMedium.Both,
                    rating = SourceContentRating.Mature,
                    icon = ImageRef(url = "https://cdn.example.com/a.png", sourceId = "a"),
                    pinned = true,
                    locked = false,
                ),
                state.sources.single(),
            )
        }

    @Test
    fun `a source with a blank icon address has no icon`() =
        runHomeTest(sources = listOf(testInstalled("a").copy(iconUrl = " "), testInstalled("b"))) {
            assertNull(state.sources[0].icon)
            assertNull(state.sources[1].icon)
        }

    @Test
    fun `a restricted source is locked while restricted content is locked`() =
        runHomeTest(
            sources =
                listOf(
                    testInstalled("safe"),
                    testInstalled("restricted", rating = SourceContentRating.Restricted),
                    testInstalled("raised", ratingOverride = SourceContentRating.Restricted),
                    testInstalled("lowered", rating = SourceContentRating.Restricted, ratingOverride = SourceContentRating.Safe),
                ),
            rules = locked,
        ) {
            assertEquals(listOf(false, true, true, true), state.sources.map { it.locked })
            assertEquals(listOf("safe", "restricted", "raised", "lowered"), listedIds)
        }

    @Test
    fun `a restricted source is open by default`() =
        runHomeTest(sources = listOf(testInstalled("restricted", rating = SourceContentRating.Restricted))) {
            assertFalse(state.sources.single().locked)
        }

    @Test
    fun `unlocking restricted content opens the locked sources`() =
        runHomeTest(sources = listOf(testInstalled("restricted", rating = SourceContentRating.Restricted)), rules = locked) {
            assertTrue(state.sources.single().locked)

            content.unlockEverything()
            settle()

            assertFalse(state.sources.single().locked)
        }

    @Test
    fun `the list follows installing and removing a source`() =
        runHomeTest(sources = listOf(testInstalled("a"))) { fake ->
            fake.add(testInstalled("b"))
            settle()
            assertEquals(listOf("a", "b"), listedIds)

            fake.remove("a")
            settle()

            assertEquals(listOf("b"), listedIds)
        }

    @Test
    fun `the list follows switching a source off and on`() =
        runHomeTest(sources = listOf(testInstalled("a"), testInstalled("b"))) { fake ->
            fake.setEnabled("a", false)
            settle()
            assertEquals(listOf("b"), listedIds)

            fake.setEnabled("a", true)
            settle()
            assertEquals(listOf("b", "a").sorted(), listedIds.sorted())
        }

    @Test
    fun `a source id the list repeats is listed once with its first entry`() {
        val first = testInstalled("a", name = "First")
        val second = testInstalled("a", name = "Second")
        val other = testInstalled("b")
        runHomeTest(
            repository =
                { fake ->
                    object : InstalledSourceRepository by fake {
                        override val installed: Flow<List<InstalledSource>> = flowOf(listOf(first, other, second))
                    }
                },
        ) {
            assertEquals(listOf("a", "b"), listedIds)
            assertEquals("First", state.sources.first().name)
        }
    }

    @Test
    fun `a source that repeats an id and is switched off in its first entry is left out entirely`() {
        val first = testInstalled("a", enabled = false)
        val second = testInstalled("a", enabled = true)
        runHomeTest(
            repository =
                { fake ->
                    object : InstalledSourceRepository by fake {
                        override val installed: Flow<List<InstalledSource>> = flowOf(listOf(first, second))
                    }
                },
        ) {
            assertTrue(state.sources.isEmpty())
        }
    }

    @Test
    fun `opening a source asks the navigation layer to open it`() =
        runHomeTest(sources = listOf(testInstalled("a"))) {
            send(BrowseHomeEvent.OpenSource("a"))

            assertEquals(BrowseHomeDestination.OpenSource("a"), state.navRequest?.destination)
        }

    @Test
    fun `a locked source can be opened to explain itself`() =
        runHomeTest(sources = listOf(testInstalled("r", rating = SourceContentRating.Restricted)), rules = locked) {
            send(BrowseHomeEvent.OpenSource("r"))

            assertEquals(BrowseHomeDestination.OpenSource("r"), state.navRequest?.destination)
        }

    @Test
    fun `a request is cleared only by its own id`() =
        runHomeTest(sources = listOf(testInstalled("a"))) {
            send(BrowseHomeEvent.OpenSource("a"))
            val request = checkNotNull(state.navRequest)

            send(BrowseHomeEvent.NavHandled(request.id + 1))
            assertEquals(request, state.navRequest)

            send(BrowseHomeEvent.NavHandled(request.id))
            assertNull(state.navRequest)
        }

    @Test
    fun `opening the same source twice is two requests`() =
        runHomeTest(sources = listOf(testInstalled("a"))) {
            send(BrowseHomeEvent.OpenSource("a"))
            val first = checkNotNull(state.navRequest)
            send(BrowseHomeEvent.NavHandled(first.id))

            send(BrowseHomeEvent.OpenSource("a"))

            assertTrue(checkNotNull(state.navRequest).id != first.id)
        }

    @Test
    fun `a request survives the list changing`() =
        runHomeTest(sources = listOf(testInstalled("a"))) { fake ->
            send(BrowseHomeEvent.OpenSource("a"))
            val request = state.navRequest

            fake.add(testInstalled("b"))
            settle()

            assertEquals(request, state.navRequest)
            assertEquals(listOf("a", "b"), listedIds)
        }

    @Test
    fun `Browse opens on the Boundless page`() =
        runHomeTest(sources = listOf(testInstalled("a"))) {
            assertEquals(BrowsePill.Info, state.selected)
        }

    @Test
    fun `a pill of an installed source shows its page in place`() =
        runHomeTest(sources = listOf(testInstalled("a"), testInstalled("b"))) {
            send(BrowseHomeEvent.SelectPill(BrowsePill.Source("b")))
            assertEquals(BrowsePill.Source("b"), state.selected)
            assertEquals(null, state.navRequest)

            send(BrowseHomeEvent.SelectPill(BrowsePill.Info))
            assertEquals(BrowsePill.Info, state.selected)
        }

    @Test
    fun `a pill of a source that is not listed is ignored`() =
        runHomeTest(sources = listOf(testInstalled("a"))) {
            send(BrowseHomeEvent.SelectPill(BrowsePill.Source("gone")))

            assertEquals(BrowsePill.Info, state.selected)
        }

    @Test
    fun `the Boundless page takes over when the selected source goes away`() =
        runHomeTest(sources = listOf(testInstalled("a"), testInstalled("b"))) { fake ->
            send(BrowseHomeEvent.SelectPill(BrowsePill.Source("b")))

            fake.setEnabled("b", false)
            settle()

            assertEquals(BrowsePill.Info, state.selected)
        }

    @Test
    fun `switching a source off that is not selected keeps the selection`() =
        runHomeTest(sources = listOf(testInstalled("a"), testInstalled("b"))) { fake ->
            send(BrowseHomeEvent.SelectPill(BrowsePill.Source("b")))

            fake.setEnabled("a", false)
            settle()

            assertEquals(BrowsePill.Source("b"), state.selected)
        }

    @Test
    fun `the first load is one span that ends with the first list`() =
        runHomeTest(sources = listOf(testInstalled("a")), settle = false) {
            assertEquals(listOf("begin screen.browseHome.load"), tracer.events)

            settle()
            assertEquals(listOf("begin screen.browseHome.load", "end screen.browseHome.load"), tracer.events)

            send(BrowseHomeEvent.OpenSource("a"))
            assertEquals(2, tracer.events.size)
        }

    @Test
    fun `leaving before the list was read still ends the span`() =
        runHomeTest(settle = false) {
            leave()

            assertEquals(listOf("begin screen.browseHome.load", "end screen.browseHome.load"), tracer.events)
        }

    @Test
    fun `the list is built on the default lane`() =
        runHomeTest(sources = listOf(testInstalled("a"))) {
            assertTrue(defaultLane.dispatched > 0)
        }
}
