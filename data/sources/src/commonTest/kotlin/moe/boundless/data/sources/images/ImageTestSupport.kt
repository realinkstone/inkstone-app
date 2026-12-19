package moe.boundless.data.sources.images

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.images.ImageRef
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.coroutines.CoroutineContext

internal const val IMAGE_DEVICE_AGENT = "DeviceWebView/1.0"
internal const val IMAGE_SOURCE_ID = "ext"
internal const val CDN_ORIGIN = "https://cdn.example.com"
internal const val CDN_COVER = "$CDN_ORIGIN/a.jpg"

/** A reference to [url] from the default source, so a test names only what it cares about. */
internal fun coverRef(
    url: String = CDN_COVER,
    sourceId: String? = IMAGE_SOURCE_ID,
    headers: Map<String, String>? = null,
    scrambled: Boolean = false,
) = ImageRef(url = url, sourceId = sourceId, headers = headers, scrambled = scrambled)

/** A session as a solve or a login would leave it, valid for ever unless a test says otherwise. */
internal fun imageSession(
    origin: String,
    cookies: String = "cf_clearance=abc",
    agent: String = "SolvedAgent/2.0",
) = ChallengeSession(
    origin = origin,
    cookieHeader = cookies,
    userAgent = agent,
    mode = ChallengeMode.CookieBridge,
    solvedAtEpochMillis = 0L,
    expiresAtEpochMillis = Long.MAX_VALUE,
)

/** Every origin a lookup asked for, in order, over a store that answers from [inner]. */
internal class RecordingSessionStore(
    private val inner: ChallengeSessionStore = FakeChallengeSessionStore(),
) : ChallengeSessionStore by inner {
    val asked = mutableListOf<String>()

    override suspend fun sessionFor(origin: String): ChallengeSession? {
        asked += origin
        return inner.sessionFor(origin)
    }
}

/** A policy that allows only the hosts in [allowedHosts], and answers every other host with a refusal. */
internal fun policyAllowing(vararg allowedHosts: String) =
    FakeHostPolicy { _, host ->
        if (host in allowedHosts) HostAccess.Allowed else HostAccess.HostNotAllowed
    }

/** An [ImageAgentMemory] in memory that records what it was asked and told. */
internal class FakeImageAgentMemory : ImageAgentMemory {
    val agents = mutableMapOf<Pair<String, String>, String>()
    val asked = mutableListOf<Pair<String, String>>()
    val forgotten = mutableListOf<String>()

    override suspend fun agentFor(
        sourceId: String,
        origin: String,
    ): String? {
        asked += sourceId to origin
        return agents[sourceId to origin]
    }

    override suspend fun learn(
        sourceId: String,
        origin: String,
        userAgent: String?,
    ) {
        if (userAgent == null) agents.remove(sourceId to origin) else agents[sourceId to origin] = userAgent
    }

    override suspend fun forget(sourceId: String) {
        forgotten += sourceId
        agents.keys.removeAll { it.first == sourceId }
    }
}

/** The resolver over doubles, with the handles a test reads. */
internal class ResolverRig(
    val policy: HostPolicy = FakeHostPolicy(),
    val store: RecordingSessionStore = RecordingSessionStore(),
    val agents: FakeImageAgentMemory = FakeImageAgentMemory(),
) {
    val webView = FakeWebViewHost(IMAGE_DEVICE_AGENT)
    val registry = WebViewHostRegistry().also { it.host = webView }
    val resolver = SourceImageRequestResolver(policy, store, registry, agents)

    suspend fun resolve(ref: ImageRef) = resolver.resolve(ref)

    /** Saves [session] in the underlying store. */
    suspend fun save(session: ChallengeSession) {
        store.save(session)
    }
}

/** The headers of a request whose name matches [name] ignoring case. */
internal fun Map<String, String>.named(name: String) = entries.filter { it.key.equals(name, ignoreCase = true) }

/** Records `begin` and `end` of every span, so a test sees the order against its own events. */
internal class RecordingTracer(
    val events: MutableList<String> = mutableListOf(),
) : Tracer {
    override fun begin(name: String): TraceSpan {
        events += "begin $name"
        return TraceSpan { events += "end $name" }
    }
}

/** Dispatchers a test can tell apart. Each runs its work where it is called and counts the dispatches. */
internal class CountingDispatchers : DispatcherProvider {
    class Counting : CoroutineDispatcher() {
        var dispatched = 0
            private set

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            dispatched++
            block.run()
        }
    }

    override val io = Counting()
    override val default = Counting()
    override val main = Counting()
}

/** Dispatchers that run everything where it is called. */
internal object InlineDispatchers : DispatcherProvider {
    override val io: CoroutineDispatcher = Dispatchers.Unconfined
    override val default: CoroutineDispatcher = Dispatchers.Unconfined
    override val main: CoroutineDispatcher = Dispatchers.Unconfined
}
