package moe.boundless.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.content.CoverMarkFeed
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryPreferences
import moe.boundless.data.testing.FakeResponseCacheInvalidator
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.coroutines.CoroutineContext

/** The id of the source every browse test opens. */
internal const val SOURCE_ID = "src"

/**
 * Makes a state holder the way the Apple `ScreenHolder` does, inside a [ViewModelStore], so a test can end its life with
 * [ViewModelStore.clear] exactly as leaving a screen does.
 */
internal inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

/** A test dispatcher that counts what it was asked to run, to prove that work went to the lane it was meant for. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CountingDispatcher(
    scheduler: TestCoroutineScheduler,
) : CoroutineDispatcher() {
    private val delegate = StandardTestDispatcher(scheduler)

    /** How many blocks were dispatched so far. */
    var dispatched: Int = 0
        private set

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        dispatched += 1
        delegate.dispatch(context, block)
    }
}

/** The lanes of a test: the main and io ones are [main], the default one is its own so that work sent to it is visible. */
internal class TestLanes(
    main: CoroutineDispatcher,
    default: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = main
    override val default: CoroutineDispatcher = default
    override val main: CoroutineDispatcher = main
}

/**
 * Runs [block] with a test dispatcher as the main one, which the scope of every state holder uses, and puts the main
 * dispatcher back afterwards. The block runs on the same test scheduler, so it can advance the holder's work.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runScreenTest(block: suspend TestScope.(TestDispatcher) -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block(dispatcher) }
    } finally {
        Dispatchers.resetMain()
    }
}

/** A page of [size] titles whose ids are `p<page>i<index>` and so never repeat across pages. */
internal fun titlesOf(
    page: Int,
    size: Int = 20,
    rating: ContentRating? = null,
): List<SourceManga> = List(size) { index -> testManga(mangaId = "p${page}i$index", title = "Title $page-$index", contentRating = rating) }

/** [count] pages of [size] titles each, for `FakeSourceClient.servePages`. */
internal fun pagesOf(
    count: Int,
    size: Int = 20,
    rating: ContentRating? = null,
): List<List<SourceManga>> = List(count) { titlesOf(it, size, rating) }

/**
 * The source screen over fakes, made inside a [ViewModelStore] as the Apple holder does. The default lane is a counting
 * dispatcher of its own, so a test can prove the work went there.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class BrowseFixture(
    private val scope: TestScope,
    sources: List<InstalledSource>,
    val client: FakeSourceClient,
    rules: ContentRules,
    private val dispatcher: TestDispatcher,
    layout: BrowseLayout = BrowseLayout.TopBar,
) {
    val defaultLane = CountingDispatcher(dispatcher.scheduler)
    val installed = FakeInstalledSourceRepository(sources)
    val runtime = FakeSourceRuntime().also { it.clients[SOURCE_ID] = client }
    val content = FakeContentAccess(rules)
    val appearance = FakeAppearancePreferences(AppearanceSettings(browseLayout = layout))
    val libraryPreferences = FakeLibraryPreferences()
    val library = FakeLibrary()
    val markFeed = CoverMarkFeed(libraryPreferences, FakeLibraryContentPreferences(), content, library)
    val clock = FakeClock()
    val cache = FakeResponseCacheInvalidator()
    val tracer = RecordingTracer()
    private val store = ViewModelStore()
    val viewModel: SourceBrowseViewModel =
        store.host {
            SourceBrowseViewModel(
                SOURCE_ID,
                runtime,
                installed,
                content,
                appearance,
                markFeed,
                cache,
                clock,
                tracer,
                TestLanes(dispatcher, defaultLane),
            )
        }

    val state: SourceBrowseUiState get() = viewModel.state.value

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: SourceBrowseEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()

    /** The ids of the cards in the grid, in order. */
    val shownIds: List<String> get() = state.items.map { it.mangaId }

    /** Every state the screen publishes from now on, one entry per change the view would see. */
    fun recordStates(): List<SourceBrowseUiState> {
        val seen = mutableListOf<SourceBrowseUiState>()
        scope.backgroundScope.launch(UnconfinedTestDispatcher(dispatcher.scheduler)) { viewModel.state.collect { seen += it } }
        return seen
    }
}

/** Holds every search of this client until [gate] opens, then answers as it did before. */
internal fun FakeSourceClient.holdSearchesUntil(gate: CompletableDeferred<Unit>) {
    val answer = searchHandler
    searchHandler = { query ->
        gate.await()
        answer(query)
    }
}

/** Serves a page of 20 new titles with a cursor for as long as it is asked, and counts nothing else. */
internal fun FakeSourceClient.serveEndlessly(rating: ContentRating? = null) {
    var served = 0
    searchHandler = {
        val page = served++
        Outcome.Success(SourceSearchPage(titlesOf(page, rating = rating), """{"p":${page + 1}}"""))
    }
}

/** Runs [block] on a source screen that has read the installed list, unless [settle] is false. */
internal fun runBrowseTest(
    sources: List<InstalledSource> = listOf(testInstalled(id = SOURCE_ID)),
    feeds: List<SourceFeed> = emptyList(),
    pages: List<List<SourceManga>>? = pagesOf(3),
    rules: ContentRules = ContentRules(),
    settle: Boolean = true,
    layout: BrowseLayout = BrowseLayout.TopBar,
    block: suspend BrowseFixture.() -> Unit,
) = runScreenTest { dispatcher ->
    val client = FakeSourceClient(sourceId = SOURCE_ID, feeds = feeds)
    if (pages != null) client.servePages(pages)
    val fixture = BrowseFixture(this, sources, client, rules, dispatcher, layout)
    try {
        if (settle) fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}
