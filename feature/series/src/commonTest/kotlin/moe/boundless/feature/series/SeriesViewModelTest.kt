package moe.boundless.feature.series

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
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.library.TrackerStatuses
import moe.boundless.data.metadata.MetadataRepository
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.testing.FakeChapterListPreferences
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeCoverPanoramaPreferences
import moe.boundless.data.testing.FakeCustomCovers
import moe.boundless.data.testing.FakeDownloadQueue
import moe.boundless.data.testing.FakeDownloadStore
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryPreferences
import moe.boundless.data.testing.FakeLinkedSources
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeResponseCacheInvalidator
import moe.boundless.data.testing.FakeSeriesPagePreferences
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeStatisticsPreferences
import moe.boundless.data.testing.FakeTitleOverrideStore
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.series.library.GatedReadMarks
import moe.boundless.feature.series.library.RecordingLibrary
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The id of the source every series test opens, and the title on it. */
internal const val SOURCE_ID = "src"
internal const val MANGA_ID = "m1"
internal val SERIES = SeriesRef(SOURCE_ID, MANGA_ID)

/** [count] chapters numbered from 1 in ascending source order, with ids `c1`, `c2` and so on. */
internal fun chaptersOf(count: Int): List<SourceChapter> =
    List(count) {
        testChapter(
            id = "c${it + 1}",
            name = "Chapter ${it + 1}",
            number =
                (
                    it +
                        1
                ).toDouble(),
        )
    }

/** Makes a state holder the way the Apple `ScreenHolder` does, so a test can end its life with [ViewModelStore.clear]. */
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

/** The series screen over fakes, made inside a [ViewModelStore] as the Apple holder does. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SeriesFixture(
    private val scope: TestScope,
    sources: List<InstalledSource>,
    val fake: FakeSourceClient,
    client: SourceClient,
    rules: ContentRules,
    settings: ChapterListSettings,
    private val dispatcher: TestDispatcher,
    val seriesPage: FakeSeriesPagePreferences? = null,
    val panorama: FakeCoverPanoramaPreferences? = null,
    metadata: MetadataRepository? = null,
    trackerStatuses: TrackerStatuses? = null,
) {
    val defaultLane = CountingDispatcher(dispatcher.scheduler)
    val installed = FakeInstalledSourceRepository(sources)
    val runtime = FakeSourceRuntime().also { it.clients[SOURCE_ID] = client }
    val content = FakeContentAccess(rules)
    val readMarks = FakeReadMarks()

    /** The library as a test seeds and reads it, and the same library as the page sees it, with its calls recorded. */
    val library = FakeLibrary()
    val libraryCalls = RecordingLibrary(library)
    val linkedSources = FakeLinkedSources(library)
    val libraryPreferences = FakeLibraryPreferences()
    val markCalls = GatedReadMarks(readMarks)
    val cache = FakeResponseCacheInvalidator()
    val preferences = FakeChapterListPreferences(settings)
    val tracer = RecordingTracer()
    val downloadStore = FakeDownloadStore()
    val downloadQueue = FakeDownloadQueue(downloadStore)
    val bookmarks = FakeChapterBookmarks()
    val titleOverrides = FakeTitleOverrideStore()
    val customCovers = FakeCustomCovers()
    val readingHistory = FakeReadingHistory()
    val statistics = FakeStatisticsPreferences()
    private val store = ViewModelStore()
    val viewModel: SeriesViewModel =
        store.host {
            SeriesViewModel(
                SERIES,
                runtime,
                installed,
                content,
                libraryCalls,
                markCalls,
                cache,
                preferences,
                tracer,
                TestLanes(dispatcher, defaultLane),
                downloadStore,
                downloadQueue,
                seriesPage,
                panorama,
                linkedSources,
                libraryPreferences,
                stars = bookmarks,
                titleOverrides = titleOverrides,
                customCovers = customCovers,
                history = readingHistory,
                statistics = statistics,
                metadata = metadata,
                trackerStatuses = trackerStatuses,
            )
        }

    val state: SeriesUiState get() = viewModel.state.value

    /** The ids of the rows in the list, in order. */
    val rowIds: List<String> get() = state.chapters.rows.map { it.id }

    /** Runs everything that is ready, then the work it started, until nothing is left. */
    fun settle() = dispatcher.scheduler.advanceUntilIdle()

    /** Sends [event] as the view would and lets the screen react. */
    fun send(event: SeriesEvent) {
        viewModel.onEvent(event)
        settle()
    }

    /** Leaves the screen: ends the state holder's life as `ScreenHolder.close` does. */
    fun leave() = store.clear()

    /** Every state the screen publishes from now on. */
    fun recordStates(): List<SeriesUiState> {
        val seen = mutableListOf<SeriesUiState>()
        scope.backgroundScope.launch(UnconfinedTestDispatcher(dispatcher.scheduler)) { viewModel.state.collect { seen += it } }
        return seen
    }
}

/** Holds every details call of this client until [gate] opens, then answers as it did before. */
internal fun FakeSourceClient.holdDetailsUntil(gate: CompletableDeferred<Unit>) {
    val answer = detailsHandler
    detailsHandler = { id ->
        gate.await()
        answer(id)
    }
}

/** Holds every chapters call of this client until [gate] opens, then answers as it did before. */
internal fun FakeSourceClient.holdChaptersUntil(gate: CompletableDeferred<Unit>) {
    val answer = chaptersHandler
    chaptersHandler = { id ->
        gate.await()
        answer(id)
    }
}

/** A client that answers the release date calls through [dates] and everything else as [inner] does. */
internal class DatesGateClient(
    private val inner: FakeSourceClient,
    private val dates: suspend () -> Outcome<ChapterDates?>,
) : SourceClient by inner {
    /** How many release date calls were made. */
    var dateCalls: Int = 0
        private set

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> {
        dateCalls += 1
        return dates()
    }
}

/**
 * Runs [block] on a series screen over a source that answers [details] and [chapters], once it has read the installed list,
 * unless [settle] is false. [prepare] changes the fake client before the screen is made, [wrap] puts a client of the test's
 * own in front of it.
 */
internal fun runSeriesTest(
    sources: List<InstalledSource> = listOf(testInstalled(id = SOURCE_ID)),
    details: SourceManga = testManga(mangaId = MANGA_ID, title = "A Series"),
    chapters: List<SourceChapter> = chaptersOf(30),
    rules: ContentRules = ContentRules(),
    settings: ChapterListSettings = ChapterListSettings(),
    seriesPage: FakeSeriesPagePreferences? = null,
    panorama: FakeCoverPanoramaPreferences? = null,
    prepare: FakeSourceClient.() -> Unit = {},
    wrap: (FakeSourceClient) -> SourceClient = { it },
    settle: Boolean = true,
    metadata: MetadataRepository? = null,
    trackerStatuses: TrackerStatuses? = null,
    block: suspend SeriesFixture.() -> Unit,
) = runScreenTest { dispatcher ->
    val fake = FakeSourceClient(sourceId = SOURCE_ID)
    fake.detailsHandler = { Outcome.Success(details) }
    fake.chaptersHandler = { Outcome.Success(chapters) }
    fake.prepare()
    val fixture =
        SeriesFixture(this, sources, fake, wrap(fake), rules, settings, dispatcher, seriesPage, panorama, metadata, trackerStatuses)
    try {
        if (settle) fixture.settle()
        fixture.block()
    } finally {
        fixture.leave()
    }
}

/** The loading of the page and the events that need no particular case of the content rules or the chapter list. */
class SeriesViewModelTest {
    private val fullDetails =
        testManga(
            mangaId = MANGA_ID,
            title = "A Series",
            image = "https://cdn.example.com/cover.jpg",
            headers = mapOf("Referer" to "https://example.com"),
            summary = "A synopsis.",
            tags = listOf("Action", "Drama"),
            publisher = "Publisher",
            status = "ongoing",
            contentRating = ContentRating.Unknown,
            medium = SourceMedium.Comics,
            author = "Writer / Artist",
            communityRating = 7.5,
        )

    @Test
    fun `a page that has read nothing is loading with an empty state`() =
        runSeriesTest(settle = false) {
            assertEquals(SeriesUiState(), state)
        }

    @Test
    fun `a ready page shows the header and the chapters`() =
        runSeriesTest(details = fullDetails, sources = listOf(testInstalled(id = SOURCE_ID, name = "Source Name"))) {
            assertEquals(SeriesPhase.Ready, state.phase)
            val header = state.header
            assertEquals("A Series", header?.title)
            assertEquals("https://cdn.example.com/cover.jpg", header?.cover?.url)
            assertEquals(SOURCE_ID, header?.cover?.sourceId)
            assertEquals(mapOf("Referer" to "https://example.com"), header?.cover?.headers)
            assertEquals(false, header?.coverBlurred)
            assertEquals("Writer / Artist", header?.author)
            assertEquals("A synopsis.", header?.synopsis)
            assertEquals(listOf("Action", "Drama"), header?.tags)
            assertEquals(MangaStatus.Ongoing, header?.status)
            assertEquals("Publisher", header?.publisher)
            assertEquals(ContentRating.Unknown, header?.rating)
            assertEquals(7.5, header?.communityRating)
            assertEquals("Source Name", header?.sourceName)
            assertEquals(SourceMedium.Comics, header?.medium)
            assertEquals(30, state.chapters.total)
            assertEquals(30, state.chapters.rows.size)
            assertFalse(state.chapters.isLoading)
            assertNull(state.chapters.error)
            assertNull(state.error)
            assertNull(state.message)
            assertNull(state.navRequest)
            assertFalse(state.isRefreshing)
        }

    @Test
    fun `a field the source left out is null or empty`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, image = null)) {
            val header = state.header
            assertNull(header?.cover)
            assertNull(header?.author)
            assertNull(header?.synopsis)
            assertNull(header?.publisher)
            assertNull(header?.rating)
            assertNull(header?.communityRating)
            assertEquals(emptyList(), header?.tags)
            assertEquals(MangaStatus.Unknown, header?.status)
        }

    @Test
    fun `the details and the chapters are each asked for once`() =
        runSeriesTest {
            assertEquals(listOf(MANGA_ID), fake.detailsCalls)
            assertEquals(listOf(MANGA_ID), fake.chaptersCalls)
            assertEquals(listOf(SOURCE_ID), runtime.requested)
            assertEquals(0, cache.invalidations)
        }

    @Test
    fun `the page is built on the default dispatcher`() =
        runSeriesTest {
            assertTrue(defaultLane.dispatched > 0)
        }

    @Test
    fun `a slow chapter list does not hide the title`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdChaptersUntil(gate) }) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("A Series", state.header?.title)
            assertTrue(state.chapters.isLoading)
            assertTrue(state.chapters.rows.isEmpty())
            assertNull(state.resume)

            gate.complete(Unit)
            settle()

            assertFalse(state.chapters.isLoading)
            assertEquals(30, state.chapters.rows.size)
            assertEquals("c1", state.resume?.chapterId)
        }
    }

    @Test
    fun `slow details keep the page loading until they arrive`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdDetailsUntil(gate) }) {
            assertEquals(SeriesPhase.Loading, state.phase)
            assertNull(state.header)
            assertTrue(state.chapters.rows.isEmpty())

            gate.complete(Unit)
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(30, state.chapters.rows.size)
        }
    }

    @Test
    fun `the header is published before the chapter list`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdChaptersUntil(gate) }, settle = false) {
            val seen = recordStates()
            settle()
            gate.complete(Unit)
            settle()

            val firstReady = seen.first { it.phase == SeriesPhase.Ready }
            assertEquals("A Series", firstReady.header?.title)
            assertTrue(firstReady.chapters.rows.isEmpty())
            assertEquals(
                30,
                seen
                    .last()
                    .chapters.rows.size,
            )
        }
    }

    @Test
    fun `a span is recorded around the first load`() =
        runSeriesTest {
            assertEquals(listOf("begin screen.series.load", "end screen.series.load"), tracer.events)
        }

    @Test
    fun `a failed first load ends the span too`() =
        runSeriesTest(prepare = { detailsHandler = { Outcome.Failure(AppError.Network("offline")) } }) {
            assertEquals(listOf("begin screen.series.load", "end screen.series.load"), tracer.events)
        }

    @Test
    fun `leaving before the details arrive ends the span`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdDetailsUntil(gate) }) {
            assertEquals(listOf("begin screen.series.load"), tracer.events)

            leave()

            assertEquals(listOf("begin screen.series.load", "end screen.series.load"), tracer.events)
            gate.complete(Unit)
        }
    }

    @Test
    fun `the synopsis expands and collapses`() =
        runSeriesTest {
            assertFalse(state.synopsisExpanded)

            send(SeriesEvent.ToggleSynopsis)
            assertTrue(state.synopsisExpanded)

            send(SeriesEvent.ToggleSynopsis)
            assertFalse(state.synopsisExpanded)
        }

    @Test
    fun `an unknown message id and an unknown request id clear nothing`() =
        runSeriesTest {
            val before = state

            send(SeriesEvent.MessageShown(99))
            send(SeriesEvent.NavHandled(99))

            assertSame(before, state)
        }

    @Test
    fun `a chapter error is kept apart from the page error`() =
        runSeriesTest(prepare = { chaptersHandler = { Outcome.Failure(AppError.Source("Script failed.")) } }) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertNull(state.error)
            assertEquals("Script failed.", state.chapters.error?.message)
            assertEquals(ErrorKind.Source, state.chapters.error?.kind)
            assertEquals("A Series", state.header?.title)
            assertTrue(state.chapters.rows.isEmpty())
        }
}
