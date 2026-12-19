package moe.boundless.data.sources.webview.challenge

import app.cash.turbine.test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.contracts.ChallengeSessionStoreContract
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SITE = "https://a.example"

/**
 * The SQLite and secret store session store passes the same contract as the fake, with a real orphan row for a session
 * whose cookies were lost, then proves what only it decides: a cookie never reaches a table, and a relaunch finds what
 * was kept.
 */
class SqlChallengeSessionStoreTest : ChallengeSessionStoreContract() {
    private val fixture = SqlStoreFixture()

    override fun newStore(now: () -> Long): ChallengeSessionStore = fixture.open(now)

    /** Saves [saved] for real, then loses the cookie secrets and opens a store with an empty memory over what is left. */
    override fun reopenWithoutCookies(
        now: () -> Long,
        saved: List<ChallengeSession>,
    ): ChallengeSessionStore {
        runBlocking {
            val first = fixture.open(now)
            saved.forEach { first.save(it) }
        }
        fixture.secrets.values.clear()
        return fixture.open(now)
    }

    @Test
    fun `the cookies are in the secret store under the origin and no table holds them`() =
        runTest {
            fixture.open().save(fixture.session(cookies = "cf_clearance=topsecret"))

            assertEquals("cf_clearance=topsecret", fixture.secrets.values[SecretKeys.sessionCookies(SITE)])
            assertTrue(fixture.rows().none { "topsecret" in it }, fixture.rows().toString())
        }

    @Test
    fun `the row keeps the agent the mode and the times`() =
        runTest {
            fixture.open().save(fixture.session(agent = "Real/9", mode = ChallengeMode.WebviewPassthrough, expiresAt = 4_000))

            assertEquals(listOf(SITE, "Real/9", "WebviewPassthrough", 1_000L, 4_000L), fixture.rowOf(SITE))
        }

    @Test
    fun `a session with no expiry keeps a null expiry`() =
        runTest {
            fixture.open().save(fixture.session(expiresAt = null))

            assertNull(fixture.rowOf(SITE)?.get(4))
        }

    @Test
    fun `a saved session is found whole after a relaunch`() =
        runTest {
            val saved = fixture.session(mode = ChallengeMode.WebviewPassthrough)
            fixture.open().save(saved)

            assertEquals(saved, fixture.open().sessionFor(SITE))
        }

    @Test
    fun `saving again replaces the row and the cookies`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session(cookies = "old", agent = "Old/1"))

            store.save(fixture.session(cookies = "new", agent = "New/2"))

            assertEquals(1, fixture.rows().size)
            assertEquals("new", fixture.secrets.values[SecretKeys.sessionCookies(SITE)])
            assertEquals(fixture.session(cookies = "new", agent = "New/2"), fixture.open().sessionFor(SITE))
        }

    @Test
    fun `an expired row reads as absent after a relaunch`() =
        runTest {
            fixture.open().save(fixture.session(expiresAt = 5_000))
            fixture.nowMillis = 5_001

            assertNull(fixture.open().sessionFor(SITE))
        }

    @Test
    fun `a mode this version does not know reads as a cookie bridge`() =
        runTest {
            fixture.insertRow(SITE, mode = "Quantum")
            fixture.secrets.put(SecretKeys.sessionCookies(SITE), "cf_clearance=x")

            assertEquals(ChallengeMode.CookieBridge, fixture.open().sessionFor(SITE)?.mode)
        }

    @Test
    fun `an empty cookie value reads as no session`() =
        runTest {
            fixture.insertRow(SITE, mode = "CookieBridge")
            fixture.secrets.put(SecretKeys.sessionCookies(SITE), "")

            assertNull(fixture.open().sessionFor(SITE))
        }

    @Test
    fun `the orphan row stays until the next save replaces it`() =
        runTest {
            fixture.open().save(fixture.session())
            fixture.secrets.values.clear()
            val store = fixture.open()

            assertNull(store.sessionFor(SITE))
            assertEquals(1, fixture.rows().size)

            store.save(fixture.session(cookies = "fresh"))
            assertEquals(1, fixture.rows().size)
            assertEquals("fresh", fixture.open().sessionFor(SITE)?.cookieHeader)
        }

    @Test
    fun `invalidate removes the orphan row`() =
        runTest {
            fixture.open().save(fixture.session())
            fixture.secrets.values.clear()
            val store = fixture.open()

            assertIs<Outcome.Success<Unit>>(store.invalidate(SITE))

            assertTrue(fixture.rows().isEmpty())
        }

    @Test
    fun `a secret store that refuses to read gives no session now and the session once it opens`() =
        runTest {
            val saved = fixture.session()
            fixture.open().save(saved)
            val store = fixture.open()
            val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
            fixture.secrets.failure = locked

            assertNull(store.sessionFor(SITE))
            val warning = fixture.log.entries.single()
            assertEquals(LogLevel.Warning, warning.level)
            assertEquals("Could not read the saved a.example session: ${locked.message}", warning.message)

            fixture.secrets.failure = null
            assertEquals(saved, store.sessionFor(SITE))
        }

    @Test
    fun `a relaunch finds each site it is asked about`() =
        runTest {
            fixture.open().save(fixture.session(origin = "https://a.example"))
            fixture.open().save(fixture.session(origin = "https://b.example", cookies = "b=1"))
            val store = fixture.open()

            assertEquals("b=1", store.sessionFor("https://b.example")?.cookieHeader)
            assertNull(store.sessionFor("https://c.example"))
        }

    @Test
    fun `observe on a fresh store loads the session from the row`() =
        runTest {
            val saved = fixture.session()
            fixture.open().save(saved)

            fixture.open().observe(SITE).test {
                assertEquals(saved, awaitItem())
            }
        }

    @Test
    fun `observe emits when everything is forgotten`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session())

            store.observe(SITE).test {
                assertEquals(fixture.session(), awaitItem())
                store.invalidateAll()
                assertNull(awaitItem())
            }
        }

    @Test
    fun `a session whose cookies could not be kept is still observed as live`() =
        runTest {
            val store = fixture.open()
            fixture.secrets.failure = AppError.Storage("locked")

            store.observe(SITE).test {
                assertNull(awaitItem())
                store.save(fixture.session())
                assertEquals(fixture.session(), awaitItem())
            }
        }
}
