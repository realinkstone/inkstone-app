package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.network.NetworkSettings
import moe.boundless.core.preferences.NetworkPreferences
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private class MemoryNetworkPreferences(
    initial: NetworkSettings,
) : NetworkPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<NetworkSettings> = state

    override suspend fun update(change: (NetworkSettings) -> NetworkSettings) {
        state.value = change(state.value)
    }

    override suspend fun current(): NetworkSettings = state.value
}

private const val SITE = "https://a.example"
private const val OTHER = "https://b.example"

@OptIn(ExperimentalCoroutinesApi::class)
class KeepSitesVerifiedTest {
    private val clock = FakeClock()
    private val now get() = clock.now().toEpochMilliseconds()
    private val store = FakeChallengeSessionStore { now }
    private val board = SecurityStatusBoard(clock)
    private val solver = RecordingSolver()
    private val host = FakeWebViewHost()
    private val registry = WebViewHostRegistry().also { it.host = host }
    private val preferences = MemoryNetworkPreferences(NetworkSettings(keepSitesVerified = true))

    private val inFront = MutableStateFlow(true)

    private fun TestScope.keeper() =
        KeepSitesVerified(
            store,
            solver,
            registry,
            preferences,
            board,
            InMemoryErrorLog(),
            clock,
            TestDispatchers(StandardTestDispatcher(testScheduler)),
            inFront,
        )

    private suspend fun save(
        origin: String,
        expiresIn: Duration,
        solvedAgo: Duration = 1.days,
        mode: ChallengeMode = ChallengeMode.CookieBridge,
        agent: String = "SavedUA",
    ) = store.save(
        ChallengeSession(origin, "cf_clearance=x", agent, mode, now - solvedAgo.inWholeMilliseconds, now + expiresIn.inWholeMilliseconds),
    )

    /** Asks for the renewals of one pass, answering each so the pass moves on. */
    private suspend fun TestScope.pass(keeper: KeepSitesVerified): Int {
        var asked = 0
        val job = launch { asked = keeper.lookOnce() }
        runCurrent()
        var answered = 0
        while (answered < solver.requests.size) {
            solver.answer(answered, ChallengeResult(solved = true))
            answered++
            runCurrent()
        }
        job.join()
        return asked
    }

    @Test
    fun `a site whose clearance runs out within fifteen minutes is renewed quietly`() =
        runTest {
            save(SITE, expiresIn = 10.minutes)

            assertEquals(1, pass(keeper()))

            val request = solver.requests.single()
            assertEquals(SolveReason.Renewal, request.reason)
            assertEquals(false, request.mayOpenBrowser)
            assertEquals("$SITE/", request.url)
            assertEquals(host.userAgent, request.userAgent)
        }

    @Test
    fun `no site is renewed while the app is in the background and the next pass in front renews it`() =
        runTest {
            save(SITE, expiresIn = 10.minutes)
            val keeper = keeper()
            inFront.value = false

            assertEquals(0, pass(keeper))
            assertEquals(0, solver.requests.size)

            inFront.value = true
            assertEquals(1, pass(keeper))
            assertEquals(1, solver.requests.size)
        }

    @Test
    fun `a site with a clearance that lasts is left alone`() =
        runTest {
            save(SITE, expiresIn = 40.minutes)

            assertEquals(0, pass(keeper()))
        }

    @Test
    fun `a site not verified for two weeks is not kept alive`() =
        runTest {
            save(SITE, expiresIn = 5.minutes, solvedAgo = 15.days)

            assertEquals(0, pass(keeper()))
        }

    @Test
    fun `a site that is held on the board is not tried again hidden`() =
        runTest {
            save(SITE, expiresIn = 5.minutes)
            board.needsYou(SITE)

            assertEquals(0, pass(keeper()))
        }

    @Test
    fun `the switch off asks nothing`() =
        runTest {
            preferences.update { it.copy(keepSitesVerified = false) }
            save(SITE, expiresIn = 5.minutes)

            assertEquals(0, pass(keeper()))
        }

    @Test
    fun `a check the reader or a source waits on goes first so nothing is renewed meanwhile`() =
        runTest {
            save(SITE, expiresIn = 5.minutes)
            solver.pending(OTHER)

            assertEquals(0, pass(keeper()))
        }

    @Test
    fun `a site that browses as its saved agent is renewed as that agent`() =
        runTest {
            save(SITE, expiresIn = 5.minutes, mode = ChallengeMode.WebviewPassthrough, agent = "SavedUA")

            pass(keeper())

            assertEquals("SavedUA", solver.requests.single().userAgent)
        }

    @Test
    fun `the first look comes after the app has settled and then repeats`() =
        runTest {
            save(SITE, expiresIn = 5.minutes)
            val keeper = keeper()

            keeper.start()
            keeper.start()
            advanceTimeBy(30.seconds)
            runCurrent()
            assertEquals(0, solver.requests.size)
            advanceTimeBy(20.seconds)
            runCurrent()
            assertEquals(1, solver.requests.size)
            solver.answer(0, ChallengeResult(solved = true))
            runCurrent()
            advanceTimeBy(5.minutes)
            runCurrent()
            assertEquals(2, solver.requests.size)
            solver.answer(1, ChallengeResult(solved = true))
            runCurrent()
        }
}
