package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.SolveReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

private const val SITE = "https://a.example"

/** Who may open a browser, and what the coordinator remembers about a site whose check did not clear. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeCoordinatorBoardTest {
    @Test
    fun `a reader always gets the browser a renewal never does and a request only while Open the Browser for Me is on`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler, autoOpenAtStart = false)
            runCurrent()

            harness.ask("$SITE/reader", reason = SolveReason.Reader)
            runCurrent()
            harness.clear(0)
            runCurrent()
            harness.ask("$SITE/renew", reason = SolveReason.Renewal)
            runCurrent()
            harness.clear(1)
            runCurrent()
            harness.ask("$SITE/off", reason = SolveReason.Request)
            runCurrent()
            harness.clear(2)
            runCurrent()
            harness.autoOpen.value = true
            runCurrent()
            harness.ask("$SITE/on", reason = SolveReason.Request)
            runCurrent()

            assertEquals(listOf(true, false, false, true), harness.host.challenges.map { it.request.mayOpenBrowser })
        }

    @Test
    fun `a failed check holds the site for two minutes and answers a request at once`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            runCurrent()
            harness.ask("$SITE/one")
            runCurrent()
            harness.fail(0)
            runCurrent()

            val held = harness.ask("$SITE/two")
            runCurrent()

            assertEquals(1, harness.host.challenges.size)
            assertEquals(listOf(ChallengeResult(solved = false)), held.answers)
            assertEquals(Setback.Failed, harness.board.standingOf(SITE)?.setback)
        }

    @Test
    fun `a check that needs the reader is remembered and says so`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler, autoOpenAtStart = false)
            runCurrent()
            val first = harness.ask("$SITE/one")
            runCurrent()
            harness.needsPerson(0)
            runCurrent()

            val held = harness.ask("$SITE/two")
            runCurrent()

            assertEquals(listOf(ChallengeResult(solved = false, needsPerson = true)), first.answers)
            assertEquals(listOf(ChallengeResult(solved = false, needsPerson = true)), held.answers)
            assertEquals(1, harness.host.challenges.size)
            harness.clock.advance(19.minutes)
            assertTrue(harness.board.holds(SITE, browserMayOpen = false))
            harness.clock.advance(2.minutes)
            assertFalse(harness.board.holds(SITE, browserMayOpen = false))
        }

    @Test
    fun `with Open the Browser for Me on a site that needs the reader is asked again after two minutes`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            runCurrent()
            harness.ask("$SITE/one")
            runCurrent()
            harness.needsPerson(0)
            runCurrent()

            harness.clock.advance(3.minutes)
            harness.ask("$SITE/two")
            runCurrent()

            assertEquals(2, harness.host.challenges.size)
        }

    @Test
    fun `a reader is never held by what the board remembers`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler, autoOpenAtStart = false)
            runCurrent()
            harness.ask("$SITE/one")
            runCurrent()
            harness.needsPerson(0)
            runCurrent()

            harness.ask("$SITE/reader", reason = SolveReason.Reader)
            runCurrent()

            assertEquals(2, harness.host.challenges.size)
            assertTrue(
                harness.host.challenges
                    .last()
                    .request.mayOpenBrowser,
            )
        }

    @Test
    fun `a reader who asked during a hidden attempt is started again with the browser`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler, autoOpenAtStart = false)
            runCurrent()
            val hidden = harness.ask("$SITE/one")
            val reader = harness.ask("$SITE/reader", reason = SolveReason.Reader)
            runCurrent()
            harness.needsPerson(0)
            runCurrent()

            assertEquals(listOf(ChallengeResult(solved = false, needsPerson = true)), hidden.answers)
            assertEquals(emptyList(), reader.answers)
            assertEquals(2, harness.host.challenges.size)
            assertTrue(
                harness.host.challenges
                    .last()
                    .request.mayOpenBrowser,
            )
            harness.clear(1, html = "<html>cleared</html>")
            runCurrent()
            assertEquals(listOf(ChallengeResult(solved = true, html = "<html>cleared</html>")), reader.answers)
        }

    @Test
    fun `a check that clears wipes what the board held against the site`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            runCurrent()
            harness.ask("$SITE/one")
            runCurrent()
            harness.fail(0)
            runCurrent()
            harness.clock.advance(3.minutes)
            harness.ask("$SITE/two")
            runCurrent()
            harness.clear(1)
            runCurrent()

            assertNull(harness.board.standingOf(SITE))
        }
}
