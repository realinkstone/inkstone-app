package moe.boundless.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.testing.FakeClock
import moe.boundless.data.library.MemoryOpenReaderSafety
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeChapterListPreferences
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeNovelMarks
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReaderPreferences
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.FakeSourceSafetyPreferences
import moe.boundless.data.testing.FakeStatisticsPreferences
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.open.ReaderOpener
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.replace.ReaderReplace
import moe.boundless.feature.reader.session.ProgressSink
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderServices
import moe.boundless.feature.reader.session.ReaderSession
import moe.boundless.feature.reader.translation.ReaderTranslation
import kotlin.time.Duration

internal const val SRC = "src"
internal const val MANGA = "m1"
internal val SERIES = SeriesRef(SRC, MANGA)

/** [count] chapters numbered from 1 in ascending order with ids `c1`, `c2` and so on. */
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

/** Three picture pages for a comic chapter. */
internal fun comicPages(count: Int = 3): ChapterContent =
    ChapterContent(
        pages =
            List(count) {
                "https://cdn.example.com/p$it.jpg"
            },
        headers = mapOf("Referer" to "https://example.com/"),
        text = null,
    )

internal inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

/** The reader over fakes: one source with [chapters], a title, a history and the read marks. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ReaderFixture(
    private val scope: TestScope,
    val dispatcher: TestDispatcher,
    sources: List<InstalledSource>,
    val client: FakeSourceClient,
    rules: ContentRules,
    settings: ReaderSettings,
    private val opened: ChapterRef,
    private val controllers: (ReaderHost) -> List<ReaderController>,
) {
    val installed = FakeInstalledSourceRepository(sources)
    val runtime = FakeSourceRuntime().also { it.clients[SRC] = client }
    val content = FakeContentAccess(rules)
    val readMarks = FakeReadMarks()
    val incognito = FakeIncognitoSession()
    val safety = FakeSourceSafetyPreferences()
    val openSafety = MemoryOpenReaderSafety()
    val history = FakeReadingHistory(incognito)
    val preferences = FakeReaderPreferences(settings)
    val chapterList = FakeChapterListPreferences()
    val tracer = RecordingTracer()
    val clock = FakeClock()
    private val store = ViewModelStore()

    val opener = ReaderOpener(installed, content, runtime, readMarks, history)
    val marks = FakeNovelMarks()

    /** The platform seams. A test replaces one before the reader is first used. */
    var warmer: PageWarmer = NoPageWarmer
    var network: NetworkClassSource = UnknownNetwork
    var device: ReaderDevice = StandardDevice
    var seams: ReaderSeams = ReaderSeams()
    var translation: ReaderTranslation? = null
    var replace: ReaderReplace? = null
    var readAloud: moe.boundless.feature.reader.listen.ReadAloudService? = null
    val statistics = FakeStatisticsPreferences()

    private fun services() =
        ReaderServices(
            opener = opener,
            preferences = preferences,
            chapterList = chapterList,
            readMarks = readMarks,
            history = history,
            recorder = history,
            incognito = incognito,
            openSafety = openSafety,
            safety = safety,
            marks = marks,
            warmer = warmer,
            network = network,
            device = device,
            seams = seams,
            tracer = tracer,
            dispatchers = TestDispatcherProvider(dispatcher),
            translation = translation,
            replace = replace,
            statistics = statistics,
            readAloud = readAloud,
        )

    /** Made on first use, so a test of the opener alone does not also open a reader. */
    val viewModel: ReaderViewModel by lazy {
        store.host {
            ReaderViewModel(opened, services(), clock, controllers)
        }
    }

    val state: ReaderUiState get() = viewModel.state.value

    /** Runs what is due now. Not `advanceUntilIdle`, which would also jump over the chrome's auto hide delay. */
    fun settle() {
        viewModel
        scope.testScheduler.runCurrent()
    }

    /** Moves the virtual clock and the wall clock together, so a delayed task and a deadline agree. */
    suspend fun advance(millis: Long) {
        // What was sent before this call is handled at the time it was sent, not at the end of the step.
        scope.testScheduler.runCurrent()
        clock.advance(Duration.parse("${millis}ms"))
        scope.advanceTimeBy(millis)
        scope.testScheduler.runCurrent()
    }

    /** Runs what is due now without making the holder, for a test that cleared it and wants the work left on the lane. */
    fun runPending() = scope.testScheduler.runCurrent()

    fun send(event: ReaderEvent) = viewModel.onEvent(event)

    fun close() = store.clear()
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun runReaderTest(
    chapters: List<SourceChapter> = chaptersOf(5),
    details: SourceManga = testManga(MANGA),
    source: InstalledSource = testInstalled(SRC),
    rules: ContentRules = ContentRules(),
    settings: ReaderSettings = ReaderSettings(),
    opened: ChapterRef = ChapterRef(SERIES, "c2"),
    configure: FakeSourceClient.() -> Unit = {
        pagesHandler = { _, _, _ -> Outcome.Success(comicPages()) }
    },
    /** The parts behind the holder. A test of one controller's task leaves the real ones; a test of the holder swaps recorders in. */
    controllers: (ReaderHost) -> List<ReaderController> = ::defaultControllers,
    block: suspend ReaderFixture.() -> Unit,
) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            val client =
                FakeSourceClient(SRC).also {
                    it.detailsHandler = { Outcome.Success(details) }
                    it.chaptersHandler = { Outcome.Success(chapters) }
                    it.configure()
                }
            val fixture = ReaderFixture(this, dispatcher, listOf(source), client, rules, settings, opened, controllers)
            try {
                fixture.block()
            } finally {
                fixture.close()
            }
        }
    } finally {
        Dispatchers.resetMain()
    }
}

internal fun readState(vararg readIds: String) = ReadState(readChapterIds = readIds.toSet())

internal val FAILURE = AppError.Network("No connection.")

/** A progress sink that counts what it is told, for tests of the holder. */
internal class RecordingProgress : ProgressSink {
    var landed = 0

    override suspend fun moved(
        chapterId: String,
        fraction: Double,
        page: Int?,
        pageCount: Int?,
        chapterRange: Boolean,
    ) = Unit

    override suspend fun landed() {
        landed += 1
    }

    override suspend fun finished(chapterId: String) = Unit

    override suspend fun stitched(on: Boolean) = Unit
}

/**
 * A controller that records what it is offered and answers the events [answers] says yes to. It stands for the real one in a
 * test of the holder's routing, so the holder is tested without depending on any task's controller.
 */
internal class RecordingController(
    val host: ReaderHost,
    private val answers: (ReaderEvent) -> Boolean = { false },
) : ReaderController {
    val seen = mutableListOf<ReaderEvent>()
    var opened = 0
    var closing = 0
    var destroyed = 0
    var bodyWhenOpened: ReaderBody? = null
    val progress = RecordingProgress()

    init {
        host.progress = progress
    }

    override suspend fun handle(event: ReaderEvent): Boolean {
        seen += event
        return answers(event)
    }

    override suspend fun onOpened(session: ReaderSession) {
        opened += 1
        bodyWhenOpened = host.current.body
    }

    override suspend fun onClosing() {
        closing += 1
    }

    override suspend fun onDestroyed() {
        destroyed += 1
    }
}
