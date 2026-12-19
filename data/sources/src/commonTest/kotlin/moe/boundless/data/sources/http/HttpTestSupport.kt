package moe.boundless.data.sources.http

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.ChallengeSolver
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal const val DEVICE_AGENT = "DeviceWebView/1.0"

/**
 * A [ChallengeSolver] a test scripts. [respond] decides each solve: a result answers at once, and null leaves the solve
 * open so a test can cancel it. A test that needs the session a real solve leaves behind saves it inside [respond],
 * before it answers, as the coordinator does.
 */
internal class ScriptedSolver(
    var respond: (ChallengeRequest) -> ChallengeResult? = { ChallengeResult(solved = false) },
) : ChallengeSolver {
    override val pendingOrigins: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())
    val requests = mutableListOf<ChallengeRequest>()
    var cancelled = 0
        private set

    override fun solve(
        request: ChallengeRequest,
        callback: ChallengeCallback,
    ): Cancellable {
        requests += request
        respond(request)?.let { callback.onResult(it) }
        return Cancellable { cancelled++ }
    }
}

/**
 * The session store as the client sees it while a solve is going on. The real coordinator saves the session a solve learned
 * before it answers anyone, so the client reads it only after the solve. [learned] is what a solve will leave behind, and
 * it reaches [store] the first time the client reads after [solveHappened]. Before that the site has no session.
 */
internal class SessionsLearnedBySolve(
    private val store: FakeChallengeSessionStore,
) : ChallengeSessionStore by store {
    var learned: ChallengeSession? = null
    private var solved = false

    fun solveHappened() {
        solved = true
    }

    override suspend fun sessionFor(origin: String): ChallengeSession? {
        val session = learned
        if (solved && session != null) {
            store.save(session)
            learned = null
        }
        return store.sessionFor(origin)
    }
}

/** Everything a source HTTP client needs, wired to doubles, with the handles a test reads. */
internal class HttpHarness(
    handler: suspend (TransportRequest) -> Outcome<TransportResponse> = { FakeHttpTransport.ok("") },
) {
    val clock = FakeClock()
    val transport = FakeHttpTransport(handler)
    val sessions = FakeChallengeSessionStore { clock.now().toEpochMilliseconds() }
    val learned = SessionsLearnedBySolve(sessions)
    val solver = ScriptedSolver()
    val webView = FakeWebViewHost(DEVICE_AGENT)
    val registry = WebViewHostRegistry().also { it.host = webView }
    val log = InMemoryErrorLog()
    val client = DefaultSourceHttpClient(transport, learned, solver, registry, log, clock)

    /** The next solve clears the check, leaves [session] behind and reports the browser's [html]. */
    fun solvesWith(
        session: ChallengeSession?,
        html: String?,
    ) {
        learned.learned = session
        solver.respond = {
            learned.solveHappened()
            ChallengeResult(solved = true, html = html)
        }
    }

    /** A session as a solve or a login would leave it, valid for 30 minutes from now. */
    fun session(
        origin: String,
        cookies: String = "cf_clearance=abc",
        agent: String = "SolvedAgent/2.0",
        mode: ChallengeMode = ChallengeMode.CookieBridge,
    ) = ChallengeSession(
        origin = origin,
        cookieHeader = cookies,
        userAgent = agent,
        mode = mode,
        solvedAtEpochMillis = clock.now().toEpochMilliseconds(),
        expiresAtEpochMillis = (clock.now() + 30.minutes).toEpochMilliseconds(),
    )

    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap(),
        cache: CachePolicy = CachePolicy.Default,
    ) = client.send(SourceRequest("GET", url, headers, cache = cache))

    suspend fun post(
        url: String,
        body: String? = "x",
        headers: Map<String, String> = emptyMap(),
    ) = client.send(SourceRequest("POST", url, headers, body))
}

/** The reply Cloudflare gives a request it wants a browser for. */
internal fun cloudflareCheck(): Outcome<TransportResponse> =
    FakeHttpTransport.ok(
        body = "<html><head><title>Just a moment...</title></head></html>",
        status = 403,
        headers = mapOf("cf-mitigated" to "challenge", "server" to "cloudflare"),
    )

/** A clock that follows a test's virtual time, so a delay in the code under test moves what it reads. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SchedulerClock(
    private val scheduler: TestCoroutineScheduler,
) : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(START_MILLIS + scheduler.currentTime)

    private companion object {
        const val START_MILLIS = 1_000_000L
    }
}

internal fun Outcome<SourceResponse>.success(): SourceResponse = (this as Outcome.Success).value

internal fun Outcome<SourceResponse>.failure(): AppError = (this as Outcome.Failure).error

/** A transport handler that answers the calls in order, and keeps repeating the last answer. */
internal fun inOrder(vararg replies: Outcome<TransportResponse>): suspend (TransportRequest) -> Outcome<TransportResponse> {
    var next = 0
    return {
        val reply = replies[minOf(next, replies.lastIndex)]
        next += 1
        reply
    }
}
