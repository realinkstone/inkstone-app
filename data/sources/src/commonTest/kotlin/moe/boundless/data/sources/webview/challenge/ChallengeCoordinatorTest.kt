package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.WebViewHost
import moe.boundless.data.sources.fakes.FakeWebViewHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

private const val A = "https://a.example"
private const val B = "https://b.example"

/** The basic promises of the coordinator: one solve at a time, an answer for every caller, exactly once. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeCoordinatorTest {
    @Test
    fun `the first caller starts a solve on the host with its own request`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)

            harness.ask("$A/one", agent = "Phone/7")
            runCurrent()

            assertEquals(listOf(ChallengeRequest("$A/one", A, "Phone/7")), harness.host.challenges.map { it.request })
        }

    @Test
    fun `callers for the same page share one solve and all get its html`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val first = harness.ask("$A/one")
            val second = harness.ask("$A/one")
            runCurrent()

            assertEquals(1, harness.host.challenges.size)
            harness.clear(0, html = "<html>one</html>")
            runCurrent()

            val expected = listOf(ChallengeResult(solved = true, html = "<html>one</html>"))
            assertEquals(expected, first.answers)
            assertEquals(expected, second.answers)
        }

    @Test
    fun `a waiter is told whether the check cleared and the page and never the cookies`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()

            harness.clear(0, html = "<html>one</html>", cookies = "cf_clearance=secret", agent = "RealBrowser/9", expiresAt = 5L)
            runCurrent()

            assertEquals(listOf(ChallengeResult(solved = true, html = "<html>one</html>")), asked.answers)
        }

    @Test
    fun `a solve that did not clear fails every waiter of every page`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val one = harness.ask("$A/one")
            val two = harness.ask("$A/two")
            val other = harness.ask("$B/one")
            runCurrent()

            harness.fail(0)
            runCurrent()

            val failed = listOf(ChallengeResult(solved = false))
            assertEquals(failed, one.answers)
            assertEquals(failed, two.answers)
            assertEquals(failed, other.answers)
            assertEquals(1, harness.host.challenges.size)
        }

    @Test
    fun `a caller after a failed solve starts a fresh one once the site's backoff is over`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()
            harness.fail(0)
            runCurrent()

            harness.clock.advance(3.minutes)
            harness.ask("$A/one")
            runCurrent()

            assertEquals(listOf("$A/one", "$A/one"), harness.hostUrls)
        }

    @Test
    fun `the host is asked for one thing at a time whatever the site`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$B/one")
            runCurrent()

            assertEquals(listOf("$A/one"), harness.hostUrls)
            harness.clear(0)
            runCurrent()
            assertEquals(listOf("$A/one", "$B/one"), harness.hostUrls)
        }

    @Test
    fun `every caller is answered exactly once even after the timeout would have passed`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()
            harness.clear(0)
            runCurrent()

            advanceTimeBy(10.minutes)
            runCurrent()

            assertEquals(1, asked.answers.size)
        }

    @Test
    fun `a second report from the host for a finished solve changes nothing`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()
            harness.clear(0)
            runCurrent()

            harness.fail(0)
            runCurrent()

            assertEquals(1, asked.answers.size)
            assertTrue(asked.answers.single().solved)
        }

    @Test
    fun `the host that is installed now is the one asked`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()
            harness.clear(0)
            runCurrent()
            val later = FakeWebViewHost()
            harness.registry.host = later

            harness.ask("$B/one")
            runCurrent()

            assertEquals(1, harness.host.challenges.size)
            assertEquals(listOf("$B/one"), later.challenges.map { it.request.url })
        }

    @Test
    fun `with no web view installed a caller fails at once`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.registry.host = NoWebViewHost

            val asked = harness.ask("$A/one")
            runCurrent()

            assertEquals(listOf(ChallengeResult(solved = false)), asked.answers)
            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
        }

    @Test
    fun `a host that throws fails the waiters and is logged`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.registry.host = BrokenHost
            val one = harness.ask("$A/one")
            val two = harness.ask("$B/one")

            runCurrent()

            assertEquals(listOf(ChallengeResult(solved = false)), one.answers)
            assertEquals(listOf(ChallengeResult(solved = false)), two.answers)
            assertEquals(
                LogLevel.Error,
                harness.log.entries
                    .single()
                    .level,
            )
            assertTrue(
                "could not start" in
                    harness.log.entries
                        .single()
                        .message,
            )
        }

    @Test
    fun `a callback that throws does not stop the others being answered`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.coordinator.solve(ChallengeRequest("$A/one", A, "Device/1.0")) { error("callback broke") }
            val second = harness.ask("$A/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(1, second.answers.size)
            assertTrue(harness.log.entries.any { "callback failed" in it.message })
        }

    @Test
    fun `a later caller is served after a callback failed`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.coordinator.solve(ChallengeRequest("$A/one", A, "Device/1.0")) { error("callback broke") }
            runCurrent()
            harness.clear(0)
            runCurrent()

            val later = harness.ask("$B/one")
            runCurrent()
            harness.clear(1)
            runCurrent()

            assertFalse(later.answers.isEmpty())
        }

    /** A host whose browser cannot even start. */
    private object BrokenHost : WebViewHost by NoWebViewHost {
        override fun solveChallenge(
            request: ChallengeRequest,
            callback: ChallengeCallback,
        ): Cancellable = error("no browser")
    }
}
