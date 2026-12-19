package moe.boundless.feature.downloads.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.yield
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.PlainImageRequestResolver
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadFailureKind
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadFiles
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.downloads.DownloadsRoot
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.downloads.RetryScheduler
import moe.boundless.data.downloads.downloadsDataModule
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testInstalled
import okio.FileSystem
import okio.Path
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Instant

/** A fetcher a test scripts: it writes a page of [pageBytes] unless [respond] says otherwise, and remembers every call. */
internal class ScriptedFetcher : PageFetcher {
    val calls = ArrayList<String>()
    var pageBytes = 10
    var respond: suspend (ImageRequest, Path) -> PageFetch = { _, target ->
        FileSystem.SYSTEM.write(target) { write(ByteArray(pageBytes) { 1 }) }
        PageFetch.Saved(pageBytes.toLong())
    }

    override suspend fun fetch(
        request: ImageRequest,
        target: Path,
        timeout: kotlin.time.Duration,
    ): PageFetch {
        calls += request.url
        return respond(request, target)
    }
}

/** A descrambler a test scripts: it reverses the bytes and remembers the headers it was given. */
internal class ScriptedDescrambler : moe.boundless.core.images.ImageDescrambleGateway {
    val calls = ArrayList<Map<String, String>>()
    var failWith: moe.boundless.core.common.AppError? = null

    override suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String?,
    ): Outcome<ByteArray> {
        calls += headers
        failWith?.let { return Outcome.Failure(it) }
        return Outcome.Success(bytes.reversedArray())
    }
}

internal class MutableDownloadPreferences(
    initial: DownloadSettings = DownloadSettings(retryDelayMs = 500),
) : DownloadPreferences {
    private val state = MutableStateFlow(initial)
    override val settings = state

    override suspend fun update(change: (DownloadSettings) -> DownloadSettings) {
        state.value = change(state.value).bounded()
    }
}

internal class ScriptedNetwork : DownloadNetwork {
    var current: NetworkClass = NetworkClass.Wifi
    private val flow = MutableSharedFlow<NetworkClass>(extraBufferCapacity = 4)
    override val changes: SharedFlow<NetworkClass> = flow

    override suspend fun refresh(): NetworkClass = current

    suspend fun move(to: NetworkClass) {
        current = to
        flow.emit(to)
    }
}

/** A scheduler that remembers what the engine asked the platform for: a time and a link, or no time for a cancel. */
internal class RecordingRetryScheduler : RetryScheduler {
    data class Call(
        val atEpochMillis: Long?,
        val unmeteredOnly: Boolean,
    )

    val calls = ArrayList<Call>()

    override fun schedule(
        atEpochMillis: Long,
        unmeteredOnly: Boolean,
    ) {
        calls += Call(atEpochMillis, unmeteredOnly)
    }

    override fun cancel() {
        calls += Call(null, false)
    }
}

/** A store whose pause check suspends the way a database read does, so the workers of one chapter interleave there. */
private class SuspendingPauseStore(
    private val inner: DownloadStore,
) : DownloadStore by inner {
    override suspend fun isPaused(): Boolean {
        yield()
        return inner.isPaused()
    }
}

/** A store a test can step into: [beforeSetStatus] runs before every status write, [onIsPaused] before every pause read. */
internal class HookedStore(
    private val inner: DownloadStore,
) : DownloadStore by inner {
    var beforeSetStatus: (suspend (ChapterRef, DownloadStatus) -> Unit)? = null
    var onIsPaused: (suspend () -> Unit)? = null
    val progressWrites = ArrayList<Int>()

    override suspend fun setProgress(
        chapter: ChapterRef,
        downloadedPages: Int,
    ) {
        progressWrites += downloadedPages
        inner.setProgress(chapter, downloadedPages)
    }

    override suspend fun setStatus(
        chapter: ChapterRef,
        status: DownloadStatus,
        error: String?,
    ) {
        beforeSetStatus?.invoke(chapter, status)
        inner.setStatus(chapter, status, error)
    }

    override suspend fun isPaused(): Boolean {
        onIsPaused?.invoke()
        return inner.isPaused()
    }
}

/** The whole engine over a real in memory database, real files in a temp folder and a virtual clock. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class EngineRig(
    scheduler: TestCoroutineScheduler,
    settings: DownloadSettings = DownloadSettings(retryDelayMs = 500),
    suspendingPauseCheck: Boolean = false,
) {
    val dispatcher = StandardTestDispatcher(scheduler)
    private val dispatchers = TestDispatcherProvider(dispatcher)
    val scope = CoroutineScope(dispatcher + SupervisorJob())
    val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-engine-${Random.nextLong().toULong().toString(16)}"
    private val app =
        koinApplication {
            modules(
                downloadsDataModule,
                module {
                    single { BoundlessDatabase(createInMemoryDriver()) }
                    single<DispatcherProvider> { dispatchers }
                    single<ErrorLog> { NoErrorLog }
                    single { DownloadsRoot(root) }
                },
            )
        }
    val store: DownloadStore = app.koin.get()
    val files: DownloadFiles = app.koin.get()
    val preferences = MutableDownloadPreferences(settings)
    val runtime = FakeSourceRuntime()
    val installed = FakeInstalledSourceRepository(listOf(testInstalled("ext"), testInstalled("other")))
    val fetcher = ScriptedFetcher()
    val descrambler = ScriptedDescrambler()
    val network = ScriptedNetwork()
    val retryScheduler = RecordingRetryScheduler()
    val clients = HashMap<String, FakeSourceClient>()
    val clock =
        object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(scheduler.currentTime)
        }

    val hooks = HookedStore(store)

    val engine =
        DownloadEngine(
            store = if (suspendingPauseCheck) SuspendingPauseStore(hooks) else hooks,
            files = files,
            preferences = preferences,
            runtime = runtime,
            installed = installed,
            resolver = PlainImageRequestResolver,
            fetcher = fetcher,
            descrambler = descrambler,
            network = network,
            errorLog = NoErrorLog,
            clock = clock,
            dispatchers = dispatchers,
            scope = scope,
            retryScheduler = retryScheduler,
        )

    init {
        source("ext")
        source("other")
        engine.start()
    }

    /** Registers [sourceId] with chapters of [pages] pages each, or whatever [handler] answers. */
    fun source(
        sourceId: String,
        pages: Int = 3,
        scrambled: Boolean = false,
        handler: (suspend (String, String) -> Outcome<ChapterContent>)? = null,
    ): FakeSourceClient {
        val client = FakeSourceClient(sourceId)
        client.pagesHandler = { manga, chapter, _ ->
            handler?.invoke(manga, chapter)
                ?: Outcome.Success(
                    ChapterContent(
                        (0 until pages).map {
                            "https://img.example/$sourceId/$manga/$chapter/$it.jpg"
                        },
                        null,
                        null,
                        scrambled = scrambled,
                    ),
                )
        }
        runtime.clients[sourceId] = client
        clients[sourceId] = client
        return client
    }

    fun chapter(
        chapterId: String,
        manga: String = "m1",
        source: String = "ext",
    ) = ChapterRef(SeriesRef(source, manga), chapterId)

    fun request(
        chapterId: String,
        manga: String = "m1",
        source: String = "ext",
    ) = DownloadRequest(chapter(chapterId, manga, source), "Title $manga", "Chapter $chapterId", null)

    suspend fun record(chapter: ChapterRef): DownloadRecord? = store.record(chapter)

    /** Puts a chapter in the store as an earlier run left it: failed on the network and waiting for retry [attempt] at [dueAt]. */
    suspend fun seedWaiting(
        chapterId: String,
        attempt: Int,
        dueAt: Long,
        manga: String = "m1",
        trigger: DownloadTrigger = DownloadTrigger.Manual,
    ) {
        val chapter = chapter(chapterId, manga)
        store.enqueue(DownloadRecord(chapter, "Title $manga", "Chapter $chapterId", null, trigger))
        store.fail(chapter, "HTTP 503 downloading page 0", 0L, DownloadFailure(DownloadFailureKind.Network, attempt, dueAt))
    }

    suspend fun status(chapter: ChapterRef) = store.record(chapter)?.status

    fun novelSource(sourceId: String) {
        installed.add(testInstalled(sourceId, medium = SourceMedium.Novel))
    }

    suspend fun settings(): DownloadSettings = preferences.settings.first()

    fun close() {
        scope.cancel()
        // A module is shared by every app that loads it, so its singletons must be dropped or the next test would reuse them.
        app.close()
        FileSystem.SYSTEM.deleteRecursively(root, mustExist = false)
    }
}
