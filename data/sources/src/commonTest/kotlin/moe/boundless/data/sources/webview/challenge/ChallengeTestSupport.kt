package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore

/** Every lane on one dispatcher, so a test decides when the coordinator's coroutines run. */
internal class TestDispatchers(
    dispatcher: CoroutineDispatcher,
) : DispatcherProvider {
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

/** Runs everything where it is called, so a store test needs no scheduler and never waits for a thread. */
internal object UnconfinedDispatchers : DispatcherProvider {
    override val io: CoroutineDispatcher = Dispatchers.Unconfined
    override val default: CoroutineDispatcher = Dispatchers.Unconfined
    override val main: CoroutineDispatcher = Dispatchers.Unconfined
}

/** A store that writes a note for each save and each wipe, so a test can prove the order of events around it. */
internal class NotingSessions(
    private val inner: ChallengeSessionStore,
    private val notes: MutableList<String>,
) : ChallengeSessionStore by inner {
    override suspend fun save(session: ChallengeSession): Outcome<Unit> {
        notes += "save"
        return inner.save(session)
    }

    override suspend fun saveIfCurrent(
        session: ChallengeSession,
        readAtEpoch: Long,
    ): Outcome<Unit> {
        notes += "save"
        return inner.saveIfCurrent(session, readAtEpoch)
    }

    override suspend fun invalidateAll(): Outcome<Unit> {
        notes += "sessions"
        return inner.invalidateAll()
    }
}

/** One caller of the coordinator: what it asked and every answer it got. */
internal class Asked(
    val request: ChallengeRequest,
) {
    val answers = mutableListOf<ChallengeResult>()
    lateinit var handle: Cancellable
}

/** The coordinator over a fake host and store, with a test scheduler for its queue and its timers. */
internal class CoordinatorHarness(
    scheduler: TestCoroutineScheduler,
    autoOpenAtStart: Boolean = true,
) {
    val notes = mutableListOf<String>()
    val clock = FakeClock()
    val store = FakeChallengeSessionStore { clock.now().toEpochMilliseconds() }
    val host = FakeWebViewHost()
    val registry = WebViewHostRegistry().also { it.host = host }
    val log = InMemoryErrorLog()
    val autoOpen = MutableStateFlow(autoOpenAtStart)
    val board = SecurityStatusBoard(clock)
    val coordinator =
        ChallengeCoordinator(
            sessions = NotingSessions(store, notes),
            webView = registry,
            dispatchers = TestDispatchers(StandardTestDispatcher(scheduler)),
            errorLog = log,
            clock = clock,
            board = board,
            autoOpen = autoOpen,
        )

    /** A caller for [url]. The origin is the address's own, as the HTTP client sets it. */
    fun ask(
        url: String,
        agent: String = "Device/1.0",
        reason: SolveReason = SolveReason.Request,
    ): Asked {
        val asked = Asked(ChallengeRequest(url, checkNotNull(parseWebUrl(url)).origin, agent, reason = reason))
        asked.handle =
            coordinator.solve(asked.request) { result ->
                notes += "answer $url"
                asked.answers += result
            }
        return asked
    }

    /** The urls the host was asked for, in order. */
    val hostUrls: List<String> get() = host.challenges.map { it.request.url }

    /** The browser cleared the check behind host call [index] and reports [cookies]. */
    fun clear(
        index: Int,
        html: String? = "<html>page $index</html>",
        cookies: String? = "cf_clearance=ok",
        agent: String? = "RealBrowser/9",
        expiresAt: Long? = null,
    ) = host.finishChallenge(index, ChallengeResult(true, html, cookies, agent, expiresAt))

    fun fail(index: Int) = host.finishChallenge(index, ChallengeResult(solved = false))

    /** The host could not finish the check behind host call [index] without the reader. */
    fun needsPerson(index: Int) = host.finishChallenge(index, ChallengeResult(solved = false, needsPerson = true))
}
