package moe.boundless.data.sources.fakes

import kotlinx.serialization.json.JsonElement
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceFeed
import moe.boundless.data.sources.engine.SourceEngine
import moe.boundless.data.sources.engine.SourceEngineLoader
import moe.boundless.data.sources.engine.SourceEngineSpec

/** A [SourceEngine] with no JavaScript: records calls and answers with [respond]. The default answers `undefined`. */
internal class FakeSourceEngine(
    override val sourceId: String = "ext",
    override val feeds: List<SourceFeed> = emptyList(),
    private val methods: Set<String> = emptySet(),
    private val headersByOrigin: Map<String, Map<String, String>> = emptyMap(),
    private val respond: suspend (method: String, args: List<JsonElement?>) -> Outcome<JsonElement?> = { _, _ ->
        Outcome.Success(null)
    },
) : SourceEngine {
    val calls = mutableListOf<Pair<String, List<JsonElement?>>>()
    var closed = false
        private set

    /** What [isDead] answers, so a test can play an engine that gave up on its runtime. */
    var dead = false
    override val isDead: Boolean get() = dead

    override suspend fun hasMethod(name: String): Boolean = name in methods

    override suspend fun call(
        method: String,
        args: List<JsonElement?>,
    ): Outcome<JsonElement?> {
        if (closed) return Outcome.Failure(AppError.NotFound("The source is no longer available."))
        calls += method to args
        return respond(method, args)
    }

    override suspend fun knownHeaders(origin: String): Map<String, String>? = headersByOrigin[origin]

    override suspend fun close() {
        closed = true
    }
}

/** A [SourceEngineLoader] that records each spec it was asked to load and builds the engine with [engineFor]. */
internal class FakeSourceEngineLoader(
    private val engineFor: (SourceEngineSpec) -> Outcome<SourceEngine> = { Outcome.Success(FakeSourceEngine(it.sourceId)) },
) : SourceEngineLoader {
    val loaded = mutableListOf<SourceEngineSpec>()

    override suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine> {
        loaded += spec
        return engineFor(spec)
    }
}
