package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostChannelHandler
import moe.boundless.data.sources.engine.HostContext
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.HostServices
import moe.boundless.data.sources.engine.KnownHeaders
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.fakes.FakeBrowserVerifier
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import moe.boundless.data.sources.fakes.FakeRateLanes
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.fakes.FakeWebViewScripts
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.webview.BrowserVerifier
import moe.boundless.data.sources.webview.WebViewScripts
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The frozen fakes behind one [HostContext], so a test hands a handler a payload and reads what it did. */
internal class HandlerHarness(
    val policy: FakeHostPolicy = FakeHostPolicy(),
    val http: FakeSourceHttpClient = FakeSourceHttpClient(),
    val lanes: FakeRateLanes = FakeRateLanes(),
    val state: SourceStateStore = FakeSourceStateStore(),
    val descrambler: ImageDescrambler = FakeImageDescrambler(),
    val scripts: WebViewScripts = FakeWebViewScripts(),
    val verifier: BrowserVerifier = FakeBrowserVerifier(),
    sourceId: String = "ext",
    sourceName: String = "Ext Source",
) {
    val log = InMemoryErrorLog()
    val knownHeaders = KnownHeaders()
    val context =
        HostContext(
            sourceId = sourceId,
            sourceName = sourceName,
            services =
                HostServices(
                    http = http,
                    rateLanes = lanes,
                    stateStore = state,
                    descrambler = descrambler,
                    scripts = scripts,
                    verifier = verifier,
                    hostPolicy = policy,
                    errorLog = log,
                ),
            knownHeaders = knownHeaders,
        )

    /** The state store as the fake it usually is. */
    val fakeState: FakeSourceStateStore get() = state as FakeSourceStateStore
    val fakeScripts: FakeWebViewScripts get() = scripts as FakeWebViewScripts
    val fakeVerifier: FakeBrowserVerifier get() = verifier as FakeBrowserVerifier
    val fakeDescrambler: FakeImageDescrambler get() = descrambler as FakeImageDescrambler

    suspend fun handle(
        handler: HostChannelHandler,
        payload: JsonObject,
    ): HostReply = handler.handle(payload, context)

    /** The same handler for the same source, but as another engine would see it: its own context, the same services. */
    fun anotherEngine(): HandlerHarness =
        HandlerHarness(policy, http, lanes, state, descrambler, scripts, verifier, context.sourceId, context.sourceName)
}

internal fun text(value: String): JsonPrimitive = JsonPrimitive(value)

internal fun number(value: Number): JsonPrimitive = JsonPrimitive(value)

/** The payload of a `schedule` call as the prelude shapes it. */
internal fun scheduled(
    url: String,
    method: String? = null,
    headers: Map<String, String>? = null,
    body: JsonElement? = null,
    id: Int = 1,
): JsonObject {
    val request = mutableMapOf<String, JsonElement>("url" to JsonPrimitive(url))
    method?.let { request["method"] = JsonPrimitive(it) }
    headers?.let { request["headers"] = JsonObject(it.mapValues { header -> JsonPrimitive(header.value) }) }
    body?.let { request["body"] = it }
    return obj("id" to JsonPrimitive(id), "request" to JsonObject(request))
}

/** The value a handler resolved with. */
internal fun HostReply.resolved(): JsonElement? = assertIs<HostReply.Resolve>(this).value

/** The rejection a handler answered with. */
internal fun HostReply.rejected(): HostReply.Reject = assertIs<HostReply.Reject>(this)

internal fun assertRejected(
    kind: HostErrorKind,
    message: String,
    reply: HostReply,
    origin: String? = null,
) = assertEquals(HostReply.Reject(kind, message, origin), reply)

internal fun errorOf(message: String): JsonObject = obj("error" to JsonPrimitive(message))

internal fun valueOf(value: JsonElement = JsonNull): JsonObject = obj("value" to value)

/** A policy that lets exactly [hosts] through and refuses every other host of an installed source. */
internal fun allowing(vararg hosts: String): FakeHostPolicy =
    FakeHostPolicy { _, host ->
        if (host in
            hosts
        ) {
            HostAccess.Allowed
        } else {
            HostAccess.HostNotAllowed
        }
    }

/** A policy for a source that was removed after the engine started. */
internal fun removedSource(): FakeHostPolicy = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled }
