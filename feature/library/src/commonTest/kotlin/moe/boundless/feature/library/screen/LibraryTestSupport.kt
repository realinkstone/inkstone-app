package moe.boundless.feature.library.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.core.model.library.ChapterStars
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.preferences.ChapterBookmarks
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeCustomCovers
import moe.boundless.data.testing.FakeDownloadNetwork
import moe.boundless.data.testing.FakeDownloadStore
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryPreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeTitleMarks
import moe.boundless.data.testing.FakeTitleOverrideStore
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.library.LibraryViewModel
import kotlin.coroutines.CoroutineContext

/** The source the titles of a library test come from. */
internal const val SRC = "ext"

/** The series of title [id] of [SRC]. */
internal fun seriesOf(
    id: String,
    source: String = SRC,
): SeriesRef = SeriesRef(source, id)

/** A title to save, named for what a test cares about. */
internal fun entry(
    id: String,
    title: String = "Title $id",
    source: String = SRC,
    known: Int? = null,
    categoryIds: Set<String> = emptySet(),
    rating: ContentRating? = null,
    status: String? = null,
    medium: SourceMedium? = null,
): NewLibraryEntry =
    testNewEntry(
        mangaId = id,
        sourceId = source,
        title = title,
        known = known,
        categoryIds = categoryIds,
        rating = rating,
        status = status,
        medium = medium,
    )

/** Makes a state holder the way the Apple `ScreenHolder` does, so a test can end its life with [ViewModelStore.clear]. */
internal inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

/** A test dispatcher that counts what it was asked to run, to prove that work went to the lane it was meant for. */
@OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
internal class CountingDispatcher(
    scheduler: TestCoroutineScheduler,
    private val delegate: TestDispatcher = StandardTestDispatcher(scheduler),
) : CoroutineDispatcher(),
    Delay by delegate {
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

/** The main and io lanes are [main], the default one is its own so that work sent to it is visible. */
internal class TestLanes(
    main: CoroutineDispatcher,
    default: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = main
    override val default: CoroutineDispatcher = default
    override val main: CoroutineDispatcher = main
}

/** Runs [block] with a test dispatcher as the main one, which the scope of every state holder uses. */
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

/**
 * [LibraryPages] that records every `page` call and can hold or script them: [hold] makes the next call answer from the state it
 * saw and then wait, which is how a test makes an answer arrive late.
 */
internal class ScriptedPages(
    private val inner: LibraryPages,
) : LibraryPages by inner {
    /** Every `page` call: the query, the cursor it was given, the limit and whether the rule was the all visible one. */
    val calls: MutableList<PageCall> = mutableListOf()

    /** When set, the next call computes its answer and then waits for this before returning it. */
    var hold: CompletableDeferred<Unit>? = null

    /** Called with the number of the call (from 1) before it is answered; may suspend to hold a call. */
    var beforeCall: (suspend (Int) -> Unit)? = null

    /** Replaces the answer of a call: gets the call number and the real answer. */
    var rewrite: (suspend (Int, Outcome<LibraryPage>) -> Outcome<LibraryPage>)? = null

    /** What `sourceOptions` answers instead of the real list, when set. */
    var sourceOptionsOverride: List<LibrarySourceOption>? = null

    override suspend fun page(
        query: LibraryQuery,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<LibraryPage> {
        calls += PageCall(query, after, limit, visibility === LibraryVisibility.All)
        val number = calls.size
        beforeCall?.invoke(number)
        val real = inner.page(query, after, limit, visibility)
        val answer = rewrite?.invoke(number, real) ?: real
        val waiting = hold
        if (waiting != null) {
            hold = null
            // Not cancellable, so an answer of a query that was dropped still arrives and the holder has to ignore it.
            withContext(NonCancellable) { waiting.await() }
        }
        return answer
    }

    override suspend fun sourceOptions(): Outcome<List<LibrarySourceOption>> =
        sourceOptionsOverride?.let { Outcome.Success(it) } ?: inner.sourceOptions()
}

/** One `page` call. */
internal data class PageCall(
    val query: LibraryQuery,
    val after: LibraryCursor?,
    val limit: Int,
    val sawAllVisible: Boolean,
)

/** [CategoryRepository] that counts the collectors of its flows, to show that a stopped screen collects none. */
internal class WatchedCategories(
    private val inner: CategoryRepository,
) : CategoryRepository by inner {
    /** Collectors of `summaries` right now. */
    var summaryCollectors: Int = 0
        private set

    /** Collectors of `uncategorizedCount` right now. */
    var countCollectors: Int = 0
        private set

    override val summaries: Flow<List<CategorySummary>> =
        inner.summaries.onStart { summaryCollectors += 1 }.onCompletion { summaryCollectors -= 1 }

    override val uncategorizedCount: Flow<Int> =
        inner.uncategorizedCount.onStart { countCollectors += 1 }.onCompletion { countCollectors -= 1 }
}

/** [LibraryRepository] whose `remove` and `setPinned` can be held, and that counts the collectors of its count flows. */
internal class WatchedLibrary(
    private val inner: LibraryRepository,
) : LibraryRepository by inner {
    /** When set, the next write waits for it. */
    var hold: CompletableDeferred<Unit>? = null

    /** Collectors of `observeCount` right now. */
    var countCollectors: Int = 0
        private set

    override fun observeCount(): Flow<Int> = inner.observeCount().onStart { countCollectors += 1 }.onCompletion { countCollectors -= 1 }

    override suspend fun remove(series: Collection<SeriesRef>): Outcome<Int> {
        awaitHold()
        return inner.remove(series)
    }

    override suspend fun setPinned(
        series: Collection<SeriesRef>,
        pinned: Boolean,
    ): Outcome<Int> {
        awaitHold()
        return inner.setPinned(series, pinned)
    }

    private suspend fun awaitHold() {
        val waiting = hold
        if (waiting != null) {
            hold = null
            waiting.await()
        }
    }
}

/** The stars the reader keeps, in memory. */
internal class FakeChapterStars : ChapterBookmarks {
    val current = MutableStateFlow(ChapterStars())
    override val stars: Flow<ChapterStars> = current

    override suspend fun update(change: (ChapterStars) -> ChapterStars) {
        current.value = change(current.value)
    }
}

/** The Library tab over fakes, made inside a [ViewModelStore] as the Apple holder does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class LibraryFixture(
    val dispatcher: TestDispatcher,
    scanLimit: Int = Int.MAX_VALUE,
    settings: LibrarySettings = LibrarySettings(),
    rules: ContentRules = ContentRules(),
    libraryActions: LibraryContentSettings = LibraryContentSettings(),
    sources: List<InstalledSource> = listOf(testInstalled(SRC)),
) {
    val marks = FakeTitleMarks()
    val stars = FakeChapterStars()
    val titleOverrides = FakeTitleOverrideStore()
    val network = FakeDownloadNetwork()
    val customCovers = FakeCustomCovers()
    val library = FakeLibrary(titleMarks = marks, scanLimit = scanLimit)
    val pages = ScriptedPages(library)
    val categories = WatchedCategories(library)
    val libraryStore = WatchedLibrary(library)
    val readMarks = FakeReadMarks()
    val history = FakeReadingHistory()
    val preferences = FakeLibraryPreferences(settings)
    val libraryContent = FakeLibraryContentPreferences(libraryActions)
    val content = FakeContentAccess(rules)
    val installed = FakeInstalledSourceRepository(sources)
    val runtime = FakeSourceRuntime()
    val client = FakeSourceClient(SRC).also { runtime.clients[SRC] = it }
    val runner = FakeLibraryUpdateRunner()
    val tracer = RecordingTracer()
    val clock = FakeClock()
    val downloads = FakeDownloadStore()
    val defaultLane = CountingDispatcher(dispatcher.scheduler)
    private val store = ViewModelStore()

    /** The holder, made the first time it is asked for so that a test can fill the library first. */
    val vm: LibraryViewModel by lazy {
        store.host {
            LibraryViewModel(
                library = libraryStore,
                pages = pages,
                categories = categories,
                history = history,
                readMarks = readMarks,
                preferences = preferences,
                libraryContent = libraryContent,
                content = content,
                installed = installed,
                runtime = runtime,
                updateRunner = runner,
                tracer = tracer,
                dispatchers = TestLanes(dispatcher, defaultLane),
                clock = clock,
                downloadStore = downloads,
                stars = stars,
                titleOverrides = titleOverrides,
                customCovers = customCovers,
                network = network,
            )
        }
    }

    val state: LibraryUiState get() = vm.state.value

    /** The keys of the cards, in order. */
    val keys: List<String> get() = state.cards.map { it.key }

    /** Runs everything that is ready, then the work it started, until nothing is left. Virtual time moves to the next timer. */
    fun settle() {
        vm
        dispatcher.scheduler.advanceUntilIdle()
    }

    /** Runs what is ready now and moves no virtual time. */
    fun runNow() {
        vm
        dispatcher.scheduler.runCurrent()
    }

    /** Lets the holder read its stores first, as a view does before the reader can act, then sends [event] and settles. */
    fun send(event: LibraryEvent) {
        settle()
        vm.onEvent(event)
        settle()
    }

    /** Ends the life of the holder, as leaving the screen does. */
    fun clear() = store.clear()

    /** Saves [count] titles `t000`, `t001` and so on, in that title order. */
    fun seedTitles(
        count: Int,
        source: String = SRC,
    ) {
        for (i in 0 until count) library.seed(entry(id = "t${i.toString().padStart(3, '0')}", source = source))
    }

    /** Creates a shelf and returns it. */
    suspend fun shelf(name: String): Category = (library.create(name) as Outcome.Success).value
}
