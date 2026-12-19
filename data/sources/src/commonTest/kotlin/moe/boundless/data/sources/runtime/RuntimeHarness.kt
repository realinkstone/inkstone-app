package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.serialization.json.JsonElement
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.SingleDispatcher
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.SourceEngineSpec
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceEngine
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.images.ImageAgentMemory
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * Starts a [FakeSourceEngine] for each spec it is asked to load, keeps them, and can hold the load of a source until a
 * test lets it go. [fail] makes the next loads of a source fail.
 */
internal class ControlledLoader(
    private val respond: suspend (sourceId: String, method: String, args: List<JsonElement?>) -> Outcome<JsonElement?> =
        { _, _, _ -> resolvedNothing() },
) : SourceEngineLoader {
    val loaded = mutableListOf<SourceEngineSpec>()
    val engines = mutableListOf<FakeSourceEngine>()
    private val holds = mutableMapOf<String, CompletableDeferred<Unit>>()
    private val failures = mutableMapOf<String, Outcome.Failure>()
    private var thrown: Exception? = null

    fun hold(sourceId: String) {
        holds[sourceId] = CompletableDeferred()
    }

    fun release(sourceId: String) {
        holds.getValue(sourceId).complete(Unit)
    }

    fun fail(
        sourceId: String,
        failure: Outcome.Failure?,
    ) {
        if (failure == null) failures.remove(sourceId) else failures[sourceId] = failure
    }

    fun throwOnLoad(exception: Exception?) {
        thrown = exception
    }

    fun enginesOf(sourceId: String): List<FakeSourceEngine> = engines.filter { it.sourceId == sourceId }

    fun loadsOf(sourceId: String): Int = loaded.count { it.sourceId == sourceId }

    val open: List<String> get() = engines.filter { !it.closed }.map { it.sourceId }

    override suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine> {
        loaded += spec
        holds[spec.sourceId]?.await()
        thrown?.let { throw it }
        failures[spec.sourceId]?.let { return it }
        val engine = FakeSourceEngine(spec.sourceId) { method, args -> respond(spec.sourceId, method, args) }
        engines += engine
        return Outcome.Success(engine)
    }
}

/** A runtime over fakes, on the test scheduler. Sources are installed with [install]. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class RuntimeHarness(
    testScope: TestScope,
    val loader: ControlledLoader = ControlledLoader(),
    repository: ((FakeInstalledSourceStore) -> InstalledSourceRepository)? = null,
    imageAgents: ImageAgentMemory = ImageAgentMemory.None,
    sweepEvery: kotlin.time.Duration? = null,
    engineLoader: SourceEngineLoader = loader,
) {
    val store = FakeInstalledSourceStore()
    val settings = FakeSourceSettingsRepository()
    val cache = FakeChapterContentCache()
    val log = InMemoryErrorLog()
    val runtime =
        DefaultSourceRuntime(
            installed = repository?.invoke(store) ?: store,
            settings = settings,
            loader = engineLoader,
            cache = cache,
            errorLog = log,
            dispatchers = SingleDispatcher(StandardTestDispatcher(testScope.testScheduler)),
            imageAgents = imageAgents,
            now = { testScope.testScheduler.currentTime },
            sweepEvery = sweepEvery,
        )

    suspend fun install(
        id: String,
        name: String = id,
        code: String = "code of $id",
    ): InstalledSource = installedSource(id = id, name = name).also { store.upsert(it, code) }

    suspend fun installAll(vararg ids: String) {
        for (id in ids) install(id)
    }
}
