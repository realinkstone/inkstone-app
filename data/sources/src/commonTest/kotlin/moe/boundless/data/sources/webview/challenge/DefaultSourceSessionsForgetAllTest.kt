package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

private const val SITE = "https://a.example"

/** `forgetAll`: sessions, then the web view's own data inside a 15 second budget, then the response cache. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceSessionsForgetAllTest {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
    private val notCleared = AppError.Storage("The browser could not clear its saved data.")

    private suspend fun SessionsHarness.saveSession() {
        store.save(ChallengeSession(SITE, "sid=1", "Agent/1", ChallengeMode.CookieBridge, 1_000_000, 2_000_000))
    }

    @Test
    fun `it forgets the sessions then clears the browser then empties the response cache`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            harness.fakeHost.finishClear(0, cleared = true)

            assertEquals(Outcome.Success(Unit), result.await())
            assertEquals(listOf("sessions", "browser", "cache"), harness.notes)
            assertNull(harness.store.sessionFor(SITE))
            assertEquals(1, harness.http.invalidations)
        }

    @Test
    fun `the browser is asked only after the sessions step is done`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()

            val result = async { harness.sessions.forgetAll() }
            runCurrent()

            assertEquals(1, harness.fakeHost.clears.size)
            assertNull(harness.store.sessionFor(SITE))
            harness.fakeHost.finishClear(0, cleared = true)
            result.await()
        }

    @Test
    fun `a refused sessions step is returned and the sessions stay`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()
            harness.store.failure = locked

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            harness.fakeHost.finishClear(0, cleared = true)

            assertEquals(Outcome.Failure(locked), result.await())
            harness.store.failure = null
            assertEquals("sid=1", harness.store.sessionFor(SITE)?.cookieHeader)
        }

    @Test
    fun `a refused sessions step still clears the browser and empties the response cache`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()
            harness.store.failure = locked

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            assertEquals(1, harness.fakeHost.clears.size)
            harness.fakeHost.finishClear(0, cleared = true)
            result.await()

            assertEquals(listOf("sessions", "browser", "cache"), harness.notes)
        }

    @Test
    fun `a host that reports it could not clear is storage`() =
        runTest {
            val harness = SessionsHarness()

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            harness.fakeHost.finishClear(0, cleared = false)

            assertEquals(Outcome.Failure(notCleared), result.await())
        }

    @Test
    fun `a host that could not clear still has the response cache emptied`() =
        runTest {
            val harness = SessionsHarness()

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            harness.fakeHost.finishClear(0, cleared = false)
            result.await()

            assertEquals(1, harness.http.invalidations)
        }

    @Test
    fun `a host that never answers is storage after fifteen seconds`() =
        runTest {
            val harness = SessionsHarness()
            val result = async { harness.sessions.forgetAll() }
            runCurrent()

            advanceTimeBy(SourceLimits.clearBrowserData - 1.milliseconds)
            runCurrent()
            assertFalse(result.isCompleted)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(Outcome.Failure(notCleared), result.await())
            assertEquals(15_000L, SourceLimits.clearBrowserData.inWholeMilliseconds)
        }

    @Test
    fun `a host that never answers is cancelled and the response cache is still emptied`() =
        runTest {
            val harness = SessionsHarness()
            val result = async { harness.sessions.forgetAll() }
            runCurrent()

            advanceTimeBy(SourceLimits.clearBrowserData)
            runCurrent()
            result.await()

            assertTrue(
                harness.fakeHost.clears
                    .single()
                    .cancelled,
            )
            assertEquals(1, harness.http.invalidations)
        }

    @Test
    fun `an answer after the budget changes nothing`() =
        runTest {
            val harness = SessionsHarness()
            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            advanceTimeBy(SourceLimits.clearBrowserData)
            runCurrent()
            val failure = result.await()

            harness.fakeHost.finishClear(0, cleared = true)
            runCurrent()

            assertEquals(Outcome.Failure(notCleared), failure)
        }

    @Test
    fun `when both steps fail the sessions failure is the one returned`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()
            harness.store.failure = locked

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            harness.fakeHost.finishClear(0, cleared = false)

            assertEquals(Outcome.Failure(locked), result.await())
            assertEquals(1, harness.http.invalidations)
        }

    @Test
    fun `leaving while the browser clears cancels the host and still empties the response cache`() =
        runTest {
            val harness = SessionsHarness()
            val result = async { harness.sessions.forgetAll() }
            runCurrent()

            result.cancel()
            runCurrent()

            assertTrue(
                harness.fakeHost.clears
                    .single()
                    .cancelled,
            )
            assertEquals(1, harness.http.invalidations)
        }

    @Test
    fun `with no web view installed there is nothing to clear and it succeeds`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()
            harness.registry.host = NoWebViewHost

            assertEquals(Outcome.Success(Unit), harness.sessions.forgetAll())

            assertNull(harness.store.sessionFor(SITE))
            assertEquals(1, harness.http.invalidations)
        }

    @Test
    fun `it forgets the sessions of every site`() =
        runTest {
            val harness = SessionsHarness()
            harness.saveSession()
            harness.store.save(ChallengeSession("https://b.example", "x=1", "A", ChallengeMode.WebviewPassthrough, 1_000_000, 2_000_000))

            val result = async { harness.sessions.forgetAll() }
            runCurrent()
            harness.fakeHost.finishClear(0, cleared = true)
            result.await()

            assertNull(harness.store.sessionFor(SITE))
            assertNull(harness.store.sessionFor("https://b.example"))
        }
}
