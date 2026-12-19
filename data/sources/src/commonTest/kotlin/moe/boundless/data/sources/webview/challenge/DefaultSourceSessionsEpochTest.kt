package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.LoginResult
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private const val SITE = "https://a.example"

/** Sessions the reader cleared stay cleared: a login or a solve that was under way cannot save them back. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceSessionsEpochTest {
    private fun session() = ChallengeSession(SITE, "sid=1", "Agent/1", ChallengeMode.CookieBridge, 1_000_000, 2_000_000)

    @Test
    fun `a login that finishes after the sessions were cleared saves nothing`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.sessions.forgetAll()
            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1", "RealBrowser/9", 9_000_000))

            assertEquals(Outcome.Success(true), login.await())
            assertNull(harness.store.sessionFor(SITE))
        }

    @Test
    fun `a login that finishes after one site was forgotten saves nothing`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.sessions.forget(SITE)
            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1", "RealBrowser/9", 9_000_000))
            login.await()

            assertNull(harness.store.sessionFor(SITE))
        }

    @Test
    fun `a login that began after the clearing is saved`() =
        runTest {
            val harness = SessionsHarness()
            harness.sessions.forgetAll()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1", "RealBrowser/9", 9_000_000))
            login.await()

            assertNotNull(harness.store.sessionFor(SITE))
        }

    @Test
    fun `forgetting one site empties the response cache`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.save(session())

            harness.sessions.forget(SITE)

            assertEquals(listOf("cache"), harness.notes)
        }

    @Test
    fun `a session read before the clearing is dropped by saveIfCurrent`() =
        runTest {
            val harness = SessionsHarness()
            val readAt = harness.store.epoch

            harness.store.invalidateAll()
            harness.store.saveIfCurrent(session(), readAt)

            assertNull(harness.store.sessionFor(SITE))
        }
}
