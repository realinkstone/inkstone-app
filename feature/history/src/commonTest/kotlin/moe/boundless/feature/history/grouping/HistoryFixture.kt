package moe.boundless.feature.history.grouping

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
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.TitleMarks
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeDownloadNetwork
import moe.boundless.data.testing.FakeHistoryPreferences
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeTitleMarks
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryViewModel
import kotlin.coroutines.CoroutineContext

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
internal fun runHistoryTest(block: suspend TestScope.(TestDispatcher) -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block(dispatcher) }
    } finally {
        Dispatchers.resetMain()
    }
}

/**
 * [ReadingHistory] that counts the collectors of its rows, fails a read on demand and can hold a write: [hold] makes the next
 * write wait for it, which is how a test leaves the screen while a call is in flight.
 */
internal class WatchedHistory(
    private val inner: FakeReadingHistory,
) : ReadingHistory by inner {
    /** Collectors of `records` right now. */
    var recordCollectors: Int = 0
        private set

    /** How many reads of `records` started, collectors that ended included. */
    var recordReads: Int = 0
        private set

    /** The next this-many reads of `records` throw before they emit. */
    var failReads: Int = 0

    /** When set, the next write waits for it. */
    var hold: CompletableDeferred<Unit>? = null

    /** Every write that reached the store, as short text. */
    val writes: MutableList<String> = mutableListOf()

    override val records: Flow<List<HistoryRecord>> =
        flow {
            recordReads += 1
            if (failReads > 0) {
                failReads -= 1
                error("The history could not be read.")
            }
            inner.records.collect { emit(it) }
        }.onStart { recordCollectors += 1 }.onCompletion { recordCollectors -= 1 }

    override suspend fun remove(record: HistoryRecord): Outcome<HistoryRemoval> {
        writes += "remove ${record.series.mangaId} ${record.chapterId}"
        awaitHold()
        return inner.remove(record)
    }

    override suspend fun removeTitle(series: SeriesRef): Outcome<HistoryRemoval> {
        writes += "removeTitle ${series.mangaId}"
        awaitHold()
        return inner.removeTitle(series)
    }

    override suspend fun clear(
        range: HistoryClearRange,
        nowEpochMillis: Long,
        startOfTodayEpochMillis: Long,
    ): Outcome<HistoryRemoval> {
        writes += "clear $range $startOfTodayEpochMillis"
        awaitHold()
        return inner.clear(range, nowEpochMillis, startOfTodayEpochMillis)
    }

    override suspend fun restore(removal: HistoryRemoval): Outcome<Int> {
        writes += "restore ${removal.records.size}"
        awaitHold()
        return inner.restore(removal)
    }

    private suspend fun awaitHold() {
        val waiting = hold
        if (waiting != null) {
            hold = null
            waiting.await()
        }
    }
}

/** [LibraryRepository] that counts the collectors of the saved keys and every per title question, to show there are none. */
internal class WatchedLibrary(
    private val inner: LibraryRepository,
) : LibraryRepository by inner {
    /** Collectors of `observeSavedKeys` right now. */
    var keyCollectors: Int = 0
        private set

    /** Questions asked about one title: `observeSaved` and `get`. */
    var perTitleQuestions: Int = 0
        private set

    override fun observeSavedKeys(): Flow<Set<String>> =
        inner.observeSavedKeys().onStart { keyCollectors += 1 }.onCompletion {
            keyCollectors -=
                1
        }

    override fun observeSaved(series: SeriesRef): Flow<Boolean> {
        perTitleQuestions += 1
        return inner.observeSaved(series)
    }

    override suspend fun get(series: SeriesRef) = inner.get(series).also { perTitleQuestions += 1 }
}

/** [TitleMarks] that counts how often the downloaded titles were asked for: once per build of the list. */
internal class CountingTitleMarks(
    private val inner: FakeTitleMarks,
) : TitleMarks by inner {
    /** How many times `downloaded` was asked. */
    var builds: Int = 0
        private set

    override suspend fun downloaded(): Set<SeriesRef> {
        builds += 1
        return inner.downloaded()
    }
}

/** The History tab over fakes, made inside a [ViewModelStore] as the Apple holder does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class HistoryFixture(
    val dispatcher: TestDispatcher,
    rules: ContentRules = ContentRules(),
    libraryActions: LibraryContentSettings = LibraryContentSettings(),
    sources: List<InstalledSource> = listOf(testInstalled(SRC)),
    settings: HistorySettings = HistorySettings(),
) {
    val clock = FakeClock(NOW)
    private val savedSeries = mutableSetOf<SeriesRef>()
    val fakeHistory = FakeReadingHistory(clock = { clock.now().toEpochMilliseconds() }, savedTitles = { savedSeries })
    val history = WatchedHistory(fakeHistory)
    val fakeLibrary = FakeLibrary()
    val library = WatchedLibrary(fakeLibrary)
    val readMarks = FakeReadMarks()
    val preferences = FakeHistoryPreferences(settings)
    val libraryContent = FakeLibraryContentPreferences(libraryActions)
    val content = FakeContentAccess(rules)
    val installed = FakeInstalledSourceRepository(sources)
    val runtime = FakeSourceRuntime()
    val client = FakeSourceClient(SRC).also { runtime.clients[SRC] = it }
    val downloads = FakeTitleMarks()
    val network = FakeDownloadNetwork()
    val titleMarks = CountingTitleMarks(downloads)
    val tracer = RecordingTracer()
    val defaultLane = CountingDispatcher(dispatcher.scheduler)
    private val store = ViewModelStore()

    /** The holder, made the first time it is asked for so that a test can fill the history first. */
    val vm: HistoryViewModel by lazy {
        store.host {
            HistoryViewModel(
                history = history,
                readMarks = readMarks,
                library = library,
                preferences = preferences,
                libraryContent = libraryContent,
                content = content,
                installed = installed,
                runtime = runtime,
                titleMarks = titleMarks,
                tracer = tracer,
                dispatchers = TestLanes(dispatcher, defaultLane),
                clock = clock,
                network = network,
                zone = { ZONE },
            )
        }
    }

    val state: HistoryUiState get() = vm.state.value

    /** The rows of every section, in order. */
    val rows: List<HistoryRow> get() = state.sections.flatMap { it.rows }

    /** The titles of the rows, in order. */
    val titles: List<String> get() = rows.map { it.title }

    /** Runs everything that is ready, then the work it started, until nothing is left. */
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
    fun send(event: HistoryEvent) {
        settle()
        vm.onEvent(event)
        settle()
    }

    /** Ends the life of the holder, as leaving the screen does. */
    fun clear() = store.clear()

    /** Puts rows into the history as if they had been read. */
    fun read(vararg records: HistoryRecord) = fakeHistory.seed(*records)

    /** Saves a title to the library, so its key is among the saved keys. */
    fun save(
        series: SeriesRef,
        title: String = series.mangaId,
    ) {
        savedSeries += series
        fakeLibrary.seed(testNewEntry(mangaId = series.mangaId, sourceId = series.sourceId, title = title))
    }

    /** Removes a saved title from the library. */
    suspend fun unsave(series: SeriesRef) {
        savedSeries -= series
        fakeLibrary.remove(listOf(series))
    }

    /** Lets the source list [count] chapters `c1` to `cN`, numbered the same, and answer details with no rating. */
    fun serveChapters(
        count: Int = 5,
        mangaId: String? = null,
    ) {
        client.chaptersHandler = { Outcome.Success(List(count) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) }) }
        client.detailsHandler = { Outcome.Success(testManga(mangaId ?: it)) }
    }
}
