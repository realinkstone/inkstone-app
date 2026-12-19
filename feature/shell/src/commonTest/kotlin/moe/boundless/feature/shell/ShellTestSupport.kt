package moe.boundless.feature.shell

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.HistoryHead
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeNavLayoutPreferences
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSidebarPreferences
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.shell.resume.ResumeStores

/**
 * Runs [block] with a test dispatcher as the main one, which the scope of every state holder uses, and puts the main dispatcher
 * back afterwards. The block runs on the same test scheduler, so it can advance the holder's work.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun runShellTest(block: suspend TestScope.(TestDispatcher) -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block(dispatcher) }
    } finally {
        // Ends every holder a test made, so none keeps collecting after the test.
        openStores.forEach { it.clear() }
        openStores.clear()
        Dispatchers.resetMain()
    }
}

private val openStores = mutableListOf<ViewModelStore>()

/** A store for the holders of one test, cleared when the test ends. */
internal fun newStore(): ViewModelStore = ViewModelStore().also { openStores.add(it) }

/** The source the titles of a test come from. It is the id [testInstalled] gives by default. */
internal const val SRC = "ext"

/** A phone window, upright: a bar and no sidebar. */
internal const val PHONE_WIDTH = 402.0

/** The height of the phone window. */
internal const val PHONE_HEIGHT = 874.0

/** The stock layout with the Continue Reading button switched on. */
internal val withButton: NavLayout = NavLayout().copy(continueButton = true)

/**
 * A history row with defaults: the title is `Title <manga>`, the chapter `c<number>` labelled `Chapter <number>` and read to 0.4.
 * Without a number the chapter is `c1` labelled `Special`, which the live list cannot pin down by number.
 */
internal fun record(
    manga: String,
    at: Long,
    number: Double? = 2.0,
    progress: Double = 0.4,
    source: String = SRC,
    rating: ContentRating? = null,
    chapter: String = if (number != null) "c${number.toInt()}" else "c1",
    label: String = if (number != null) "Chapter ${number.toInt()}" else "Special",
    cover: String? = null,
): HistoryRecord =
    testHistoryRecord(
        mangaId = manga,
        sourceId = source,
        chapterId = chapter,
        number = number,
        progress = progress,
        at = at,
        rating = rating,
    ).copy(chapterLabel = label, coverUrl = cover)

/**
 * [ReadingHistory] that counts the collectors of its rows and can hold them back: while [hold] is set a collector gets no row, so a
 * test can make the store answer late or never.
 */
internal class WatchedHistory(
    private val inner: FakeReadingHistory,
) : ReadingHistory by inner {
    /** Collectors of `records` right now. */
    var recordCollectors: Int = 0
        private set

    /** When set, a collector of `records` waits for it before it gets the first row. */
    var hold: CompletableDeferred<Unit>? = null

    override val records: Flow<List<HistoryRecord>> =
        flow {
            hold?.await()
            inner.records.collect { emit(it) }
        }.onStart { recordCollectors += 1 }.onCompletion { recordCollectors -= 1 }

    // The feeds follow the head and read the rows once per pace, so the head is what stays collected while a screen shows.
    override val head: Flow<HistoryHead> =
        flow {
            hold?.await()
            inner.head.collect { emit(it) }
        }.onStart { recordCollectors += 1 }.onCompletion { recordCollectors -= 1 }
}

/** [LibraryPages] that counts the collectors of its ticks, to show that the Updates read runs only where it should. */
internal class WatchedPages(
    private val inner: FakeLibrary,
) : LibraryPages by inner {
    /** Collectors of `changes` right now. */
    var tickCollectors: Int = 0
        private set

    /** How many times a page was asked for. */
    val pageCalls: Int get() = inner.pageCalls

    override val changes: Flow<Unit> = inner.changes.onStart { tickCollectors += 1 }.onCompletion { tickCollectors -= 1 }
}

/** The shell over fakes, made inside a [ViewModelStore] as the Apple holder does, so [leave] ends its life as leaving does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ShellFixture(
    layout: NavLayout = NavLayout(),
    sidebar: SidebarPreference = SidebarPreference.Auto,
    isMac: Boolean = false,
    val requests: TabSwitchRequests = TabSwitchRequests(),
    val links: AppLinkRequests = AppLinkRequests(),
    val trackerCallbacks: moe.boundless.data.tracking.TrackerCallbackInbox? = null,
    sources: List<InstalledSource> = listOf(testInstalled(SRC)),
    rules: ContentRules = ContentRules(),
    libraryActions: LibraryContentSettings = LibraryContentSettings(),
    scanLimit: Int = Int.MAX_VALUE,
    private val ownUsername: String? = null,
    private val layers: Boolean = false,
) {
    val layout = FakeNavLayoutPreferences(layout)
    val sidebar = FakeSidebarPreferences(sidebar)
    val clock = FakeClock()
    val log = InMemoryErrorLog()
    val incognito = FakeIncognitoSession()
    val fakeHistory = FakeReadingHistory(incognito = incognito, clock = { clock.now().toEpochMilliseconds() })
    val history = WatchedHistory(fakeHistory)
    val fakeLibrary = FakeLibrary(scanLimit = scanLimit)
    val library = WatchedPages(fakeLibrary)
    val readMarks = FakeReadMarks()
    val content = FakeContentAccess(rules)
    val libraryContent = FakeLibraryContentPreferences(libraryActions)
    val installed = FakeInstalledSourceRepository(sources)
    val runtime = FakeSourceRuntime()
    val client = FakeSourceClient(SRC).also { runtime.clients[SRC] = it }
    val tracer = RecordingTracer()
    val handoff = SearchHandoff()
    val community =
        moe.boundless.core.common
            .CommunityHandoff()
    val updates = FakeLibraryUpdateRunner()
    private val store = newStore()
    private val mac = isMac

    val viewModel: ShellViewModel by lazy {
        val factory =
            viewModelFactory {
                addInitializer(ShellViewModel::class) {
                    ShellViewModel(
                        isMac = mac,
                        layoutPreferences = this@ShellFixture.layout,
                        sidebarPreferences = this@ShellFixture.sidebar,
                        tabRequests = requests,
                        linkRequests = links,
                        trackerCallbacks = trackerCallbacks,
                        errorLog = log,
                        clock = clock,
                        stores = ResumeStores(history, readMarks, library, content, libraryContent, installed, runtime, incognito),
                        tracer = tracer,
                        searchHandoff = handoff,
                        communityHandoff = community,
                        libraryUpdates = updates,
                        ownUsername = { ownUsername },
                        layers = layers,
                    )
                }
            }
        ViewModelProvider.create(store, factory)[ShellViewModel::class]
    }

    val state: ShellUiState get() = viewModel.state.value

    /** The window is [width] by [height] dp. */
    fun resize(
        width: Double,
        height: Double,
    ) = viewModel.onEvent(ShellEvent.WindowResized(width, height))

    fun send(event: ShellEvent) = viewModel.onEvent(event)

    fun leave() = store.clear()

    /** Puts rows into History as if they had been read. */
    fun read(vararg records: HistoryRecord) = fakeHistory.seed(*records)

    /** Saves a title to the library, with [newCount] new chapters. Its title is `Saved <manga>`. */
    fun save(
        manga: String,
        newCount: Int = 0,
        rating: ContentRating? = null,
        pinned: Boolean = false,
        source: String = SRC,
        headers: Map<String, String>? = null,
    ) {
        val entry = testNewEntry(mangaId = manga, sourceId = source, title = "Saved $manga", rating = rating)
        fakeLibrary.seed(entry.copy(imageHeaders = headers), pinned = pinned, newCount = newCount)
    }

    /** The source lists [count] chapters `c1` to `cN`, numbered the same, and answers details with no rating. */
    fun serveChapters(count: Int = 5) {
        client.chaptersHandler = { Outcome.Success(List(count) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) }) }
        client.detailsHandler = { Outcome.Success(testManga(it)) }
    }
}

/** Starts the holder and lets its first collection run. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.started(fixture: ShellFixture): ShellFixture {
    fixture.viewModel
    advanceUntilIdle()
    return fixture
}

/** Starts the holder on a phone window and lets everything it started run. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.onPhone(fixture: ShellFixture): ShellFixture {
    started(fixture)
    fixture.resize(PHONE_WIDTH, PHONE_HEIGHT)
    advanceUntilIdle()
    return fixture
}

internal val allTabs: List<AppTab> = AppTab.Stock
