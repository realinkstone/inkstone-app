@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.ObservationResult
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryUpdatePreferences
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import moe.boundless.data.testing.FakeRateLaneStatuses
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.RecordingTracer
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testNewEntry
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Instant

/** The moment every update test starts at, in epoch milliseconds. */
internal const val NOW: Long = 1_790_000_000_000L
internal const val DAY: Long = 86_400_000L

/** A clock that follows the virtual time of the test scheduler, so a delay in the runner moves the clock it reads. */
internal class SchedulerClock(
    private val scheduler: TestCoroutineScheduler,
) : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(NOW + scheduler.currentTime)
}

/** A chapter list of [count] chapters, one day apart, the newest at [newest]: enough releases for a cadence estimate. */
internal fun chapterList(
    count: Int,
    newest: Long = NOW - 20 * DAY,
): List<SourceChapter> =
    List(count) { index ->
        testChapter(
            id = "c$index",
            name = "Chapter ${index + 1}",
            number = (index + 1).toDouble(),
            timeEpochMillis = newest - (count - 1 - index) * DAY,
        )
    }

/** Counts how many fetches overlap, in all and per source, and in which order they began. */
internal class FetchTracker {
    private var overlapping = 0
    private val overlappingPer = mutableMapOf<String, Int>()

    var calls = 0
        private set
    var maxGlobal = 0
        private set
    val maxPer = mutableMapOf<String, Int>()
    val started = mutableListOf<String>()

    suspend fun <T> track(
        source: String,
        body: suspend () -> T,
    ): T {
        calls++
        started += source
        overlapping++
        overlappingPer[source] = (overlappingPer[source] ?: 0) + 1
        if (overlapping > maxGlobal) maxGlobal = overlapping
        if ((overlappingPer[source] ?: 0) > (maxPer[source] ?: 0)) maxPer[source] = overlappingPer.getValue(source)
        try {
            return body()
        } finally {
            overlapping--
            overlappingPer[source] = overlappingPer.getValue(source) - 1
        }
    }
}

/** A runtime whose engines load only when a test says so, to see what the check does while a source is still starting. */
internal class GatedRuntime(
    private val clients: Map<String, SourceClient>,
) : SourceRuntime {
    val gates = mutableMapOf<String, CompletableDeferred<Unit>>()
    val loads = mutableListOf<String>()

    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> {
        loads += sourceId
        gates.getOrPut(sourceId) { CompletableDeferred() }.await()
        return clients[sourceId]?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.NotFound("$sourceId is not installed."))
    }

    override fun isLoaded(sourceId: String): Boolean = false

    override suspend fun invalidate(sourceId: String) = Unit
}

/**
 * A runtime that keeps at most [maxLoaded] engines, as the real one does: loading one more closes the least recently used, and
 * a client from before that fails its next call. Every source in [sourceIds] answers with [answer].
 */
internal class EvictingRuntime(
    private val maxLoaded: Int,
    private val sourceIds: Set<String>,
    private val answer: suspend (String) -> Outcome<List<SourceChapter>>,
) : SourceRuntime {
    private class Engine {
        var closed = false
        lateinit var client: FakeSourceClient
    }

    private val engines = LinkedHashMap<String, Engine>()

    /** The sources whose engine was loaded, in order. */
    val loads = mutableListOf<String>()

    /** The sources whose engine was closed to make room, in order. */
    val closed = mutableListOf<String>()

    /** How many chapter calls reached an engine that was still open. */
    var answered = 0
        private set

    override suspend fun clientFor(sourceId: String): Outcome<SourceClient> {
        if (sourceId !in sourceIds) return Outcome.Failure(AppError.NotFound("$sourceId is not installed."))
        val engine = engines.remove(sourceId) ?: load(sourceId)
        engines[sourceId] = engine
        return Outcome.Success(engine.client)
    }

    private fun load(sourceId: String): Engine {
        loads += sourceId
        if (engines.size >= maxLoaded) {
            val oldest = engines.keys.iterator().next()
            engines.remove(oldest)?.closed = true
            closed += oldest
        }
        val engine = Engine()
        engine.client =
            FakeSourceClient(sourceId).also { client ->
                client.chaptersHandler = { id ->
                    if (engine.closed) {
                        Outcome.Failure(AppError.NotFound("The engine of $sourceId was closed."))
                    } else {
                        answered++
                        answer(id)
                    }
                }
            }
        return engine
    }

    override fun isLoaded(sourceId: String): Boolean = sourceId in engines

    override suspend fun invalidate(sourceId: String) = Unit
}

/** The runner over fakes, on the virtual time of [scope]. Everything a test needs to arrange or read is a property. */
internal class UpdateHarness(
    scope: TestScope,
    sources: List<InstalledSource> = emptyList(),
    settings: LibraryUpdateSettings = LibraryUpdateSettings(),
    limits: UpdateLimits = UpdateLimits(),
    wrap: (FakeLibrary) -> LibraryRepository = { it },
    runtime: SourceRuntime? = null,
    statusStore: LibraryUpdateStatusStore? = null,
    newChapters: NewChapterSink = NoNewChapterSink,
) {
    private val installedIds = sources.mapTo(mutableSetOf()) { it.id }
    val clock = SchedulerClock(scope.testScheduler)
    val library = FakeLibrary(clock = { clock.now().toEpochMilliseconds() })
    val installed = FakeInstalledSourceRepository(sources)
    val sourceRuntime = FakeSourceRuntime()
    val lanes = FakeRateLaneStatuses()
    val preferences = FakeLibraryUpdatePreferences(settings)
    val content = FakeContentAccess()
    val libraryContent = FakeLibraryContentPreferences()
    val status = FakeLibraryUpdateStatusStore()
    val tracer = RecordingTracer()
    val log = InMemoryErrorLog()

    /** What the runner writes to: the fake library, or whatever [wrap] made of it. */
    val repository: LibraryRepository = wrap(library)

    val runner =
        DefaultLibraryUpdateRunner(
            UpdateServices(
                library = repository,
                categories = library,
                installed = installed,
                runtime = runtime ?: sourceRuntime,
                lanes = lanes,
                preferences = preferences,
                content = content,
                libraryContent = libraryContent,
                statusStore = statusStore ?: status,
                tracer = tracer,
                errorLog = log,
                clock = clock,
                dispatchers = TestDispatcherProvider(StandardTestDispatcher(scope.testScheduler)),
                newChapters = newChapters,
                limits = limits,
            ),
        )

    /** Saves [mangaIds] of [sourceId], each with the chapter total [known] and filed on [shelves]. */
    fun save(
        sourceId: String,
        vararg mangaIds: String,
        known: Int? = null,
        shelves: Set<String> = emptySet(),
        status: String? = null,
        rating: ContentRating? = null,
    ) {
        for (id in mangaIds) {
            library.seed(
                testNewEntry(mangaId = id, sourceId = sourceId, known = known, categoryIds = shelves, status = status, rating = rating),
            )
        }
    }

    /** Makes a shelf, left out of automatic checks when [tracked] is false, and returns its id. */
    suspend fun shelf(
        name: String,
        tracked: Boolean = true,
    ): String {
        val made = assertIs<Outcome.Success<Category>>(library.create(name)).value
        if (!tracked) {
            library.setOptions(
                made.id,
                CategoryOptions(trackUpdates = false, sortMode = made.sortMode, sortDescending = false, showInLibrary = true),
            )
        }
        return made.id
    }

    /** Records that a check ran at [offsetMs] from the start of the test, for the rules that read the last check. */
    suspend fun lastCheckedAt(offsetMs: Long) {
        status.record(
            LibraryUpdateStatus(
                atEpochMillis = NOW + offsetMs,
                trigger = UpdateTrigger.Manual,
                checked = 1,
                skipped = 0,
                updated = 0,
                failed = 0,
                skippedMissing = 0,
                skippedDisabled = 0,
                skippedUnreachable = 0,
                durationMs = null,
                sources = emptyMap(),
            ),
        )
    }

    /** Registers an installed source with [handler] as its chapter list call, and returns its client. */
    fun serve(
        sourceId: String,
        handler: suspend (String) -> Outcome<List<SourceChapter>>,
    ): FakeSourceClient {
        val client = FakeSourceClient(sourceId)
        client.chaptersHandler = handler
        sourceRuntime.clients[sourceId] = client
        if (installedIds.add(sourceId)) installed.add(testInstalled(sourceId))
        return client
    }

    /** A source whose every answer is [chapters]. */
    fun serve(
        sourceId: String,
        chapters: List<SourceChapter>,
    ): FakeSourceClient = serve(sourceId) { Outcome.Success(chapters) }

    suspend fun run(
        trigger: UpdateTrigger = UpdateTrigger.Manual,
        request: LibraryUpdateRequest = LibraryUpdateRequest(trigger),
    ): Outcome<LibraryUpdateReport> = runner.run(request)

    suspend fun report(request: LibraryUpdateRequest = LibraryUpdateRequest(UpdateTrigger.Manual)): LibraryUpdateReport =
        runner.run(request).report()

    /** What the library holds for a title saved by [save]. */
    suspend fun entry(
        sourceId: String,
        mangaId: String,
    ) = library.get(SeriesRef(sourceId, mangaId))
}

internal fun Outcome<LibraryUpdateReport>.report(): LibraryUpdateReport = assertIs<Outcome.Success<LibraryUpdateReport>>(this).value

/** A library that remembers every batch it was given and can refuse to write, with the reads and the rest left to the fake. */
internal class RecordingLibrary(
    private val inner: FakeLibrary,
) : LibraryRepository by inner {
    val batches = mutableListOf<List<ChapterObservation>>()
    val marked = mutableListOf<List<SeriesRef>>()
    var refuseWrites = false

    override suspend fun applyObservations(
        observations: List<ChapterObservation>,
        checkedAtEpochMillis: Long,
    ): Outcome<ObservationResult> {
        batches += observations
        if (refuseWrites) return Outcome.Failure(AppError.Storage("The library could not be saved."))
        return inner.applyObservations(observations, checkedAtEpochMillis)
    }

    override suspend fun markChecked(
        series: Collection<SeriesRef>,
        checkedAtEpochMillis: Long,
    ): Outcome<Unit> {
        marked += series.toList()
        if (refuseWrites) return Outcome.Failure(AppError.Storage("The library could not be saved."))
        return inner.markChecked(series, checkedAtEpochMillis)
    }
}

/** A library whose candidate read throws instead of returning an outcome, which no real repository does. */
internal class ThrowingLibrary(
    private val inner: FakeLibrary,
) : LibraryRepository by inner {
    override suspend fun updateCandidates(): Outcome<List<UpdateCandidate>> = error("kaboom")
}

/** A status store that says no to every record. */
internal class RefusingStatusStore : LibraryUpdateStatusStore {
    override val status: Flow<LibraryUpdateStatus?> = flowOf(null)

    override suspend fun record(status: LibraryUpdateStatus): Outcome<Unit> = Outcome.Failure(AppError.Storage("Nothing can be stored."))
}
