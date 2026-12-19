package moe.boundless.data.sources.engine

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeJsRuntime
import moe.boundless.core.testing.FakeJsRuntimeFactory
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import kotlin.test.assertIs

/** All three lanes on one dispatcher, so a test controls when every coroutine of an engine runs. */
internal class SingleDispatcher(
    dispatcher: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

/** A [ConsoleSink] that keeps what it was given. */
internal class RecordingConsoleSink : ConsoleSink {
    data class Line(
        val sourceName: String,
        val level: ConsoleLevel,
        val text: String,
    )

    val lines = mutableListOf<Line>()

    override fun write(
        sourceName: String,
        level: ConsoleLevel,
        text: String,
    ) {
        lines += Line(sourceName, level, text)
    }
}

/** A handler written as a lambda. */
internal class LambdaHandler(
    override val channel: String,
    private val answer: suspend (JsonObject, HostContext) -> HostReply,
) : HostChannelHandler {
    val payloads = mutableListOf<JsonObject>()

    override suspend fun handle(
        payload: JsonObject,
        context: HostContext,
    ): HostReply {
        payloads += payload
        return answer(payload, context)
    }
}

internal fun sourceSpec(
    id: String = "ext",
    name: String = "Ext Source",
    code: String = "module.exports.Source = class {};",
    settings: Map<String, String> = emptyMap(),
) = SourceEngineSpec(id, name, code, settings)

/**
 * Builds a [JsSourceEngineLoader] over a [ScriptedJs] runtime and the frozen fakes, all on the test scheduler, so a call's
 * timeout and a timer run in virtual time.
 */
internal class EngineHarness(
    scope: TestScope,
    val js: ScriptedJs = ScriptedJs(),
    val policy: FakeHostPolicy = FakeHostPolicy(),
    handlers: List<HostChannelHandler> = emptyList(),
    val clock: FakeClock = FakeClock(),
) {
    val log = InMemoryErrorLog()
    val console = RecordingConsoleSink()
    val http = FakeSourceHttpClient()
    val runtimes = FakeJsRuntimeFactory { FakeJsRuntime(js::respond) }
    private val services =
        HostServices(
            http = http,
            rateLanes = FakeRateLanes(),
            stateStore = FakeSourceStateStore(),
            descrambler = FakeImageDescrambler(),
            scripts = FakeWebViewScripts(),
            verifier = FakeBrowserVerifier(),
            hostPolicy = policy,
            errorLog = log,
        )
    private val loader =
        JsSourceEngineLoader(runtimes, services, handlers, SingleDispatcher(StandardTestDispatcher(scope.testScheduler)), clock, console)

    /** The runtime of the engine, which is the only one a harness creates. */
    val runtime: FakeJsRuntime get() = runtimes.created.single()

    suspend fun load(spec: SourceEngineSpec = sourceSpec()): Outcome<SourceEngine> = loader.load(spec)

    /** Loads and expects success. */
    suspend fun loadOk(spec: SourceEngineSpec = sourceSpec()): SourceEngine = assertIs<Outcome.Success<SourceEngine>>(load(spec)).value
}

internal fun obj(vararg fields: Pair<String, JsonElement>): JsonObject = JsonObject(mapOf(*fields))

internal fun text(value: String): JsonElement = JsonPrimitive(value)

/** A message whose payload is just the id a handler would reply to. */
internal fun request(id: Int): JsonObject = obj("id" to JsonPrimitive(id))

/** The payload of a timer message. */
internal fun timer(
    id: Int,
    ms: Int,
): JsonObject = obj("id" to JsonPrimitive(id), "ms" to JsonPrimitive(ms))

/** Every call of the script sends [messages] and then returns, so no call stays in flight. */
internal fun EngineHarness.scriptSends(vararg messages: Pair<String, JsonObject>) {
    js.onInvoke = { call ->
        for ((channel, payload) in messages) js.send(channel, payload)
        js.returned(call.callId, null)
    }
}

/** One call, then the coroutines it launched get to run. */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun TestScope.callOnce(engine: SourceEngine) {
    engine.call("getSearchResults", emptyList())
    runCurrent()
}
