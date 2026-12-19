package moe.boundless.data.sources.webview.challenge

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.webview.LoginRequest
import moe.boundless.core.webview.LoginResult
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SITE = "https://a.example"
private const val OTHER = "https://b.example"

/** What a screen sees: whether a site has a session, logging in, and forgetting one site. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultSourceSessionsTest {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")

    private fun session(
        origin: String = SITE,
        cookies: String = "sid=1",
    ) = ChallengeSession(origin, cookies, "Agent/1", ChallengeMode.CookieBridge, 1_000_000, 2_000_000)

    @Test
    fun `a site with no session has none`() =
        runTest {
            assertFalse(SessionsHarness().sessions.hasSession(SITE).first())
        }

    @Test
    fun `any address on the site shows its session`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.save(session())

            assertTrue(harness.sessions.hasSession("$SITE/some/page?q=1").first())
            assertFalse(harness.sessions.hasSession(OTHER).first())
        }

    @Test
    fun `a session saved by a solve counts the same as a login`() =
        runTest {
            val harness = SessionsHarness()

            harness.sessions.hasSession(SITE).test {
                assertFalse(awaitItem())
                harness.store.save(session())
                assertTrue(awaitItem())
                harness.sessions.forget(SITE)
                assertFalse(awaitItem())
            }
        }

    @Test
    fun `an address that is not http or https has no session`() =
        runTest {
            val harness = SessionsHarness()

            assertFalse(harness.sessions.hasSession("ftp://a.example").first())
            assertFalse(harness.sessions.hasSession("not a url").first())
        }

    @Test
    fun `logging in shows the page in the host with the host agent and the site origin`() =
        runTest {
            val harness = SessionsHarness()

            val login = async { harness.sessions.logIn("$SITE/login") }
            runCurrent()

            assertEquals(listOf(LoginRequest("$SITE/login", SITE, "Device/2.0")), harness.fakeHost.logins.map { it.request })
            harness.fakeHost.finishLogin(0, LoginResult(captured = false))
            login.await()
        }

    @Test
    fun `a captured login is saved with its cookies the agent and the longest expiry`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn("$SITE/login") }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1; remember=2", "RealBrowser/9", 9_000_000))

            assertEquals(Outcome.Success(true), login.await())
            val expected =
                ChallengeSession(
                    origin = SITE,
                    cookieHeader = "sid=1; remember=2",
                    userAgent = "RealBrowser/9",
                    mode = ChallengeMode.CookieBridge,
                    solvedAtEpochMillis = harness.clock.now().toEpochMilliseconds(),
                    expiresAtEpochMillis = 9_000_000,
                )
            assertEquals(expected, harness.store.sessionFor(SITE))
            assertTrue(harness.sessions.hasSession(SITE).first())
        }

    @Test
    fun `a login whose cookies carry no expiry lasts thirty days`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1", "RealBrowser/9", null))
            login.await()

            val now = harness.clock.now().toEpochMilliseconds()
            assertEquals(now + SourceLimits.loginSession.inWholeMilliseconds, harness.store.sessionFor(SITE)?.expiresAtEpochMillis)
            assertEquals(30L * 24 * 60 * 60 * 1000, SourceLimits.loginSession.inWholeMilliseconds)
        }

    @Test
    fun `a browser that did not say its agent leaves it blank`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1", null, 9_000_000))
            login.await()

            assertEquals("", harness.store.sessionFor(SITE)?.userAgent)
        }

    @Test
    fun `backing out saves nothing and reports false`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(captured = false))

            assertEquals(Outcome.Success(false), login.await())
            assertNull(harness.store.sessionFor(SITE))
        }

    @Test
    fun `a capture with no cookie header saves nothing and reports false`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(captured = true, cookieHeader = " "))

            assertEquals(Outcome.Success(false), login.await())
            assertNull(harness.store.sessionFor(SITE))
        }

    @Test
    fun `an address that is not http or https fails without asking the host`() =
        runTest {
            val harness = SessionsHarness()

            val result = harness.sessions.logIn("ftp://a.example")

            assertEquals(Outcome.Failure(AppError.InvalidInput("Only http and https addresses can be logged in to.")), result)
            assertTrue(harness.fakeHost.logins.isEmpty())
        }

    @Test
    fun `a refused save fails with storage and the login works until the app closes`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.failure = locked
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(true, "sid=1", "RealBrowser/9", 9_000_000))

            assertEquals(Outcome.Failure(locked), login.await())
            assertTrue(harness.sessions.hasSession(SITE).first())
            assertEquals("sid=1", harness.store.sessionFor(SITE)?.cookieHeader)
        }

    @Test
    fun `leaving the screen while the page is open cancels the host`() =
        runTest {
            val harness = SessionsHarness()
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            login.cancel()
            runCurrent()

            assertTrue(
                harness.fakeHost.logins
                    .single()
                    .cancelled,
            )
            assertNull(harness.store.sessionFor(SITE))
        }

    @Test
    fun `a login replaces the session a solve left for the same site`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.save(session(cookies = "cf_clearance=old"))
            val login = async { harness.sessions.logIn(SITE) }
            runCurrent()

            harness.fakeHost.finishLogin(0, LoginResult(true, "cf_clearance=old; sid=1", "RealBrowser/9", 9_000_000))
            login.await()

            assertEquals("cf_clearance=old; sid=1", harness.store.sessionFor(SITE)?.cookieHeader)
        }

    @Test
    fun `forgetting a site removes its session and no other`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.save(session(SITE))
            harness.store.save(session(OTHER))

            assertEquals(Outcome.Success(Unit), harness.sessions.forget("$SITE/anything"))

            assertNull(harness.store.sessionFor(SITE))
            assertEquals(OTHER, harness.store.sessionFor(OTHER)?.origin)
        }

    @Test
    fun `forgetting a site with no session succeeds`() =
        runTest {
            assertEquals(Outcome.Success(Unit), SessionsHarness().sessions.forget(SITE))
        }

    @Test
    fun `forgetting an address that is not http or https succeeds`() =
        runTest {
            assertEquals(Outcome.Success(Unit), SessionsHarness().sessions.forget("ftp://a.example"))
        }

    @Test
    fun `a refused removal returns the stores failure and the session stays`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.save(session())
            harness.store.failure = locked

            assertEquals(Outcome.Failure(locked), harness.sessions.forget(SITE))

            assertTrue(harness.sessions.hasSession(SITE).first())
        }

    @Test
    fun `forgetting one site leaves the browser alone and empties the response cache`() =
        runTest {
            val harness = SessionsHarness()
            harness.store.save(session())

            harness.sessions.forget(SITE)

            assertTrue(harness.fakeHost.clears.isEmpty())
            assertEquals(1, harness.http.invalidations)
        }
}
