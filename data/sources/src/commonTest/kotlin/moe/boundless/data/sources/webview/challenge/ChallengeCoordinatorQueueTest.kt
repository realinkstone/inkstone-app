package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.data.sources.SourceLimits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val A = "https://a.example"
private const val B = "https://b.example"
private const val C = "https://c.example"
private val unsolved = ChallengeResult(solved = false)

/** Who is solved next, and when a waiter leaves, by timeout or by cancelling. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeCoordinatorQueueTest {
    @Test
    fun `after a solve it moves to the next page of the same origin first`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$B/one")
            harness.ask("$A/two")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(listOf("$A/one", "$A/two"), harness.hostUrls)
        }

    @Test
    fun `with no page of the same origin it moves to the one that has waited longest`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$B/one")
            harness.ask("$C/one")
            runCurrent()

            harness.clear(0)
            runCurrent()
            harness.clear(1)
            runCurrent()

            assertEquals(listOf("$A/one", "$B/one", "$C/one"), harness.hostUrls)
        }

    @Test
    fun `a solve of one page does not answer a waiter of another page`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val one = harness.ask("$A/one")
            val two = harness.ask("$A/two")
            runCurrent()

            harness.clear(0, html = "<html>one</html>")
            runCurrent()

            assertEquals(listOf(ChallengeResult(solved = true, html = "<html>one</html>")), one.answers)
            assertTrue(two.answers.isEmpty())

            harness.clear(1, html = "<html>two</html>")
            runCurrent()
            assertEquals(listOf(ChallengeResult(solved = true, html = "<html>two</html>")), two.answers)
        }

    @Test
    fun `the next page is solved under the agent its own caller named`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one", agent = "First/1")
            harness.ask("$A/two", agent = "Second/2")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(listOf("First/1", "Second/2"), harness.host.challenges.map { it.request.userAgent })
        }

    @Test
    fun `a caller times out after two minutes counted from when it asked`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()

            advanceTimeBy(SourceLimits.challengeSolve - 1.milliseconds)
            runCurrent()
            assertTrue(asked.answers.isEmpty())

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(listOf(unsolved), asked.answers)
        }

    @Test
    fun `the time spent queued behind another page counts against the caller`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()
            advanceTimeBy(30.seconds)
            val queued = harness.ask("$B/one")
            runCurrent()

            // The first caller gives up at two minutes and the host moves to the queued page.
            advanceTimeBy(SourceLimits.challengeSolve - 30.seconds)
            runCurrent()
            assertEquals(listOf("$A/one", "$B/one"), harness.hostUrls)
            assertTrue(queued.answers.isEmpty())

            // The queued caller asked 30 seconds after the first, so it gives up 30 seconds later.
            advanceTimeBy(30.seconds)
            runCurrent()
            assertEquals(listOf(unsolved), queued.answers)
        }

    @Test
    fun `when the last waiter of the page being solved times out the host is cancelled and the next page starts`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val first = harness.ask("$A/one")
            harness.ask("$B/one")
            runCurrent()

            advanceTimeBy(SourceLimits.challengeSolve)
            runCurrent()

            assertEquals(listOf(unsolved), first.answers)
            assertTrue(harness.host.challenges[0].cancelled)
            assertEquals(listOf("$A/one", "$B/one"), harness.hostUrls)
        }

    @Test
    fun `a page somebody still waits for is not abandoned when another waiter of it times out`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()
            advanceTimeBy(60.seconds)
            val later = harness.ask("$A/one")
            runCurrent()

            advanceTimeBy(SourceLimits.challengeSolve - 60.seconds)
            runCurrent()
            assertFalse(harness.host.challenges[0].cancelled)

            advanceTimeBy(60.seconds)
            runCurrent()
            assertEquals(listOf(unsolved), later.answers)
            assertTrue(harness.host.challenges[0].cancelled)
        }

    @Test
    fun `a waiter that leaves the queue does not disturb the solve in progress`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            val queued = harness.ask("$B/one")
            runCurrent()

            queued.handle.cancel()
            runCurrent()

            assertFalse(harness.host.challenges[0].cancelled)
            assertEquals(listOf("$A/one"), harness.hostUrls)
            assertTrue(queued.answers.isEmpty())
        }

    @Test
    fun `a waiter that cancels is never answered`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()

            asked.handle.cancel()
            runCurrent()
            advanceTimeBy(SourceLimits.challengeSolve * 2)
            runCurrent()

            assertTrue(asked.answers.isEmpty())
        }

    @Test
    fun `when the last waiter of the page being solved cancels the host is cancelled and the next page starts`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val first = harness.ask("$A/one")
            harness.ask("$B/one")
            runCurrent()

            first.handle.cancel()
            runCurrent()

            assertTrue(harness.host.challenges[0].cancelled)
            assertEquals(listOf("$A/one", "$B/one"), harness.hostUrls)
        }

    @Test
    fun `the last waiter cancelling with nobody queued leaves the coordinator idle`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()

            asked.handle.cancel()
            runCurrent()

            assertTrue(harness.host.challenges[0].cancelled)
            assertTrue(
                harness.coordinator.pendingOrigins.value
                    .isEmpty(),
            )
            harness.ask("$A/one")
            runCurrent()
            assertEquals(2, harness.host.challenges.size)
        }

    @Test
    fun `one of two waiters for a page cancelling leaves the browser working`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val first = harness.ask("$A/one")
            val second = harness.ask("$A/one")
            runCurrent()

            first.handle.cancel()
            runCurrent()
            harness.clear(0)
            runCurrent()

            assertFalse(harness.host.challenges[0].cancelled)
            assertTrue(first.answers.isEmpty())
            assertEquals(1, second.answers.size)
        }

    @Test
    fun `a report from a solve that was cancelled answers nobody`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val first = harness.ask("$A/one")
            val second = harness.ask("$B/one")
            runCurrent()
            first.handle.cancel()
            runCurrent()

            // The host had not heard of the cancel yet and reports the page it was on.
            harness.clear(0)
            runCurrent()

            assertTrue(second.answers.isEmpty())
            assertEquals(2, harness.host.challenges.size)
            harness.clear(1)
            runCurrent()
            assertEquals(1, second.answers.size)
        }

    @Test
    fun `a failed report from a cancelled solve does not fail the next waiters`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val first = harness.ask("$A/one")
            val second = harness.ask("$B/one")
            runCurrent()
            first.handle.cancel()
            runCurrent()

            harness.fail(0)
            runCurrent()

            assertTrue(second.answers.isEmpty())
        }
}
