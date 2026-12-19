package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.SolveReason
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeWebViewHost
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private const val GOOD = "https://good.example"
private const val NEEDS = "https://needs.example"
private const val FLAKY = "https://flaky.example"
private const val BUSY = "https://busy.example"

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityChecksTest {
    private val clock = FakeClock()
    private val now get() = clock.now().toEpochMilliseconds()
    private val store = FakeChallengeSessionStore { now }
    private val board = SecurityStatusBoard(clock)
    private val solver = RecordingSolver()
    private val registry = WebViewHostRegistry().also { it.host = FakeWebViewHost() }
    private val autoOpen = MutableStateFlow(false)
    private val checks: SecurityChecks = DefaultSecurityChecks(store, board, solver, registry, autoOpen, clock)

    private suspend fun save(
        origin: String,
        expiresIn: kotlin.time.Duration,
    ) = store.save(ChallengeSession(origin, "cf_clearance=x", "UA", ChallengeMode.CookieBridge, now, now + expiresIn.inWholeMilliseconds))

    @Test
    fun `a site is listed by what needs the reader first then what is checking failed and verified`() =
        runTest {
            save(GOOD, 2.hours)
            board.needsYou(NEEDS)
            board.failed(FLAKY)
            solver.pending(BUSY)

            val rows = checks.sites.first()

            assertEquals(listOf(NEEDS, BUSY, FLAKY, GOOD), rows.map { it.origin })
            assertEquals(
                listOf(CheckPhase.NeedsYou, CheckPhase.Checking, CheckPhase.Failed, CheckPhase.Verified),
                rows.map { it.phase },
            )
        }

    @Test
    fun `a saved clearance past its expiry is not shown as verified`() =
        runTest {
            save(GOOD, 10.minutes)
            clock.advance(11.minutes)

            assertEquals(emptyList(), checks.sites.first())
        }

    @Test
    fun `what is held against a site is shown over its old clearance and says when it is tried again`() =
        runTest {
            save(NEEDS, 2.hours)
            board.needsYou(NEEDS)

            val row = checks.sites.first().single()

            assertEquals(CheckPhase.NeedsYou, row.phase)
            assertEquals(now + 20.minutes.inWholeMilliseconds, row.untilEpochMillis)
            autoOpen.value = true
            assertEquals(
                now + 2.minutes.inWholeMilliseconds,
                checks.sites
                    .first()
                    .single()
                    .untilEpochMillis,
            )
        }

    @Test
    fun `a verified site says when its clearance runs out`() =
        runTest {
            save(GOOD, 90.minutes)

            val row = checks.sites.first().single()

            assertEquals(CheckPhase.Verified, row.phase)
            assertEquals("good.example", row.host)
            assertEquals(now + 90.minutes.inWholeMilliseconds, row.untilEpochMillis)
        }

    @Test
    fun `verifying asks as the reader and says whether the check cleared`() =
        runTest {
            var result: Boolean? = null
            val job = launch { result = checks.verify(NEEDS) }
            runCurrent()

            val request = solver.requests.single()
            assertEquals(SolveReason.Reader, request.reason)
            assertEquals("$NEEDS/", request.url)
            assertEquals(NEEDS, request.origin)
            assertNull(result)
            solver.answer(0, ChallengeResult(solved = true))
            runCurrent()

            assertEquals(true, result)
            job.join()
        }

    @Test
    fun `a verify that was cancelled stops the check`() =
        runTest {
            val job = launch { checks.verify(NEEDS) }
            runCurrent()

            job.cancel()
            runCurrent()

            assertEquals(listOf(solver.requests.single()), solver.cancelled)
        }

    @Test
    fun `a verify that did not clear says so`() =
        runTest {
            var result: Boolean? = null
            launch { result = checks.verify(NEEDS) }
            runCurrent()

            solver.answer(0, ChallengeResult(solved = false, needsPerson = true))
            runCurrent()

            assertEquals(false, result)
        }

    @Test
    fun `forgetting a site drops its clearance and what is held against it`() =
        runTest {
            save(GOOD, 2.hours)
            board.failed(GOOD)

            checks.forget(GOOD)

            assertNull(store.sessionFor(GOOD))
            assertNull(board.standingOf(GOOD))
            assertEquals(emptyList(), checks.sites.first())
        }

    @Test
    fun `resetting the memory keeps the saved clearances`() =
        runTest {
            save(GOOD, 2.hours)
            board.needsYou(NEEDS)
            board.failed(FLAKY)

            checks.resetMemory()

            val rows = checks.sites.first()
            assertEquals(listOf(GOOD), rows.map { it.origin })
            assertTrue(rows.all { it.phase == CheckPhase.Verified })
            assertFalse(board.holds(NEEDS, browserMayOpen = false))
        }
}
