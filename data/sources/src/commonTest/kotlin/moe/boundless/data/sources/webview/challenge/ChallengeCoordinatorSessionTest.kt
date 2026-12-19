package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val A = "https://a.example"
private const val NOW = 1_000_000L

/** What a cleared check leaves in the session store, and the promise that it is there before anyone is answered. */
@OptIn(ExperimentalCoroutinesApi::class)
class ChallengeCoordinatorSessionTest {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")

    @Test
    fun `a cleared solve saves the session before it answers anyone`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(listOf("save", "answer $A/one", "answer $A/one"), harness.notes)
        }

    @Test
    fun `the session carries the cookies the agent the browser used and the clearance expiry`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0, cookies = "cf_clearance=abc; theme=dark", agent = "RealBrowser/9", expiresAt = NOW + 5_000)
            runCurrent()

            val expected =
                ChallengeSession(
                    origin = A,
                    cookieHeader = "cf_clearance=abc; theme=dark",
                    userAgent = "RealBrowser/9",
                    mode = ChallengeMode.CookieBridge,
                    solvedAtEpochMillis = harness.clock.now().toEpochMilliseconds(),
                    expiresAtEpochMillis = NOW + 5_000,
                )
            assertEquals(expected, harness.store.sessionFor(A))
        }

    @Test
    fun `a clearance with no reported expiry is trusted for thirty minutes`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0, expiresAt = null)
            runCurrent()

            val now = harness.clock.now().toEpochMilliseconds()
            assertEquals(now + SourceLimits.defaultClearance.inWholeMilliseconds, harness.store.sessionFor(A)?.expiresAtEpochMillis)
            assertEquals(30 * 60 * 1000L, SourceLimits.defaultClearance.inWholeMilliseconds)
        }

    @Test
    fun `a browser that did not say its agent leaves the agent blank`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0, agent = null)
            runCurrent()

            assertEquals("", harness.store.sessionFor(A)?.userAgent)
        }

    @Test
    fun `a new site is provisionally a cookie bridge`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(ChallengeMode.CookieBridge, harness.store.sessionFor(A)?.mode)
        }

    @Test
    fun `a site already filed as needing a web view for every page stays so`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.store.save(existing(ChallengeMode.WebviewPassthrough, expiresAt = NOW + 60_000))
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0, cookies = "cf_clearance=fresh")
            runCurrent()

            val saved = harness.store.sessionFor(A)
            assertEquals(ChallengeMode.WebviewPassthrough, saved?.mode)
            assertEquals("cf_clearance=fresh", saved?.cookieHeader)
        }

    @Test
    fun `an expired earlier session does not decide the mode`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.store.save(existing(ChallengeMode.WebviewPassthrough, expiresAt = NOW - 1))
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals(ChallengeMode.CookieBridge, harness.store.sessionFor(A)?.mode)
        }

    @Test
    fun `a refused save still answers every waiter with the page and records a warning`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.store.failure = locked
            val one = harness.ask("$A/one")
            val two = harness.ask("$A/one")
            runCurrent()

            harness.clear(0, html = "<html>one</html>")
            runCurrent()

            val answer = listOf(ChallengeResult(solved = true, html = "<html>one</html>"))
            assertEquals(answer, one.answers)
            assertEquals(answer, two.answers)
            assertEquals(
                listOf(InMemoryErrorLog.Entry("Could not keep the a.example session: ${locked.message}", LogLevel.Warning)),
                harness.log.entries,
            )
        }

    @Test
    fun `a refused save leaves the session serving this run`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.store.failure = locked
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0)
            runCurrent()

            assertEquals("cf_clearance=ok", harness.store.sessionFor(A)?.cookieHeader)
        }

    @Test
    fun `a refused save does not stop the next page being solved`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.store.failure = locked
            harness.ask("$A/one")
            val next = harness.ask("$A/two")
            runCurrent()

            harness.clear(0)
            runCurrent()
            harness.clear(1)
            runCurrent()

            assertEquals(1, next.answers.size)
            assertTrue(next.answers.single().solved)
        }

    @Test
    fun `a solve that reported no cookies saves no session but still answers`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            val asked = harness.ask("$A/one")
            runCurrent()

            harness.clear(0, cookies = null)
            runCurrent()

            assertNull(harness.store.sessionFor(A))
            assertEquals(1, asked.answers.size)
            assertTrue(asked.answers.single().solved)
        }

    @Test
    fun `a blank cookie header is the same as none`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.clear(0, cookies = "  ")
            runCurrent()

            assertNull(harness.store.sessionFor(A))
        }

    @Test
    fun `a solve that did not clear saves nothing`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            runCurrent()

            harness.fail(0)
            runCurrent()

            assertNull(harness.store.sessionFor(A))
            assertTrue(harness.notes.none { it == "save" })
        }

    @Test
    fun `each site gets its own session`() =
        runTest {
            val harness = CoordinatorHarness(testScheduler)
            harness.ask("$A/one")
            harness.ask("https://b.example/one")
            runCurrent()

            harness.clear(0, cookies = "a=1")
            runCurrent()
            harness.clear(1, cookies = "b=2")
            runCurrent()

            assertEquals("a=1", harness.store.sessionFor(A)?.cookieHeader)
            assertEquals("b=2", harness.store.sessionFor("https://b.example")?.cookieHeader)
        }

    private fun existing(
        mode: ChallengeMode,
        expiresAt: Long,
    ) = ChallengeSession(
        origin = A,
        cookieHeader = "cf_clearance=old",
        userAgent = "Old/1",
        mode = mode,
        solvedAtEpochMillis = NOW - 10_000,
        expiresAtEpochMillis = expiresAt,
    )
}
