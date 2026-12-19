package moe.boundless.data.sources.contracts

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The behavior of `ChallengeSessionStore` that does not depend on a refusing secure store. `invalidateAll forgets every
 * site` ports the Dart `invalidateAll` test; the other Dart test is the retired user agent migration, which is not
 * ported. Every [ChallengeSessionStore] must pass it. What a refusal does is tested per implementation.
 */
abstract class ChallengeSessionStoreContract {
    /** A store whose clock is [now], so a session can be made to expire without waiting. */
    internal abstract fun newStore(now: () -> Long): ChallengeSessionStore

    /**
     * The store a relaunch opens after [saved] had been persisted and their cookies then vanished from the secure store:
     * a restored backup keeps the database rows but not the secrets file, and a reset Keystore cannot open what it
     * sealed. Nothing is in memory. An implementation that persists nothing returns an empty store, which reads the same.
     */
    internal abstract fun reopenWithoutCookies(
        now: () -> Long,
        saved: List<ChallengeSession>,
    ): ChallengeSessionStore

    private var clock = 1_000L

    private fun newStore(): ChallengeSessionStore = newStore { clock }

    private fun session(
        origin: String = "https://a.example",
        expiresAt: Long? = 5_000,
        cookies: String = "cf_clearance=x",
    ) = ChallengeSession(
        origin = origin,
        cookieHeader = cookies,
        userAgent = "Agent/1.0",
        mode = ChallengeMode.CookieBridge,
        solvedAtEpochMillis = 1_000,
        expiresAtEpochMillis = expiresAt,
    )

    @Test
    fun `a site with no session has none`() =
        runTest {
            assertNull(newStore().sessionFor("https://a.example"))
        }

    @Test
    fun `a saved session is read back whole`() =
        runTest {
            val store = newStore()

            assertIs<Outcome.Success<Unit>>(store.save(session()))

            assertEquals(session(), store.sessionFor("https://a.example"))
        }

    @Test
    fun `saving again replaces the session of that site only`() =
        runTest {
            val store = newStore()
            store.save(session(origin = "https://a.example", cookies = "old"))
            store.save(session(origin = "https://b.example", cookies = "other"))

            store.save(session(origin = "https://a.example", cookies = "new"))

            assertEquals("new", store.sessionFor("https://a.example")?.cookieHeader)
            assertEquals("other", store.sessionFor("https://b.example")?.cookieHeader)
        }

    @Test
    fun `an expired session reads as absent`() =
        runTest {
            val store = newStore()
            store.save(session(expiresAt = 5_000))

            clock = 5_001

            assertNull(store.sessionFor("https://a.example"))
        }

    @Test
    fun `invalidate forgets one site and none other`() =
        runTest {
            val store = newStore()
            store.save(session(origin = "https://a.example"))
            store.save(session(origin = "https://b.example"))

            assertIs<Outcome.Success<Unit>>(store.invalidate("https://a.example"))

            assertNull(store.sessionFor("https://a.example"))
            assertEquals("https://b.example", store.sessionFor("https://b.example")?.origin)
        }

    @Test
    fun `invalidate succeeds for a site with no session`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(newStore().invalidate("https://never.example"))
        }

    @Test
    fun `invalidateAll forgets every site`() =
        runTest {
            val store = newStore()
            store.save(session(origin = "https://a.example"))
            store.save(session(origin = "https://b.example"))

            assertIs<Outcome.Success<Unit>>(store.invalidateAll())

            assertNull(store.sessionFor("https://a.example"))
            assertNull(store.sessionFor("https://b.example"))
        }

    @Test
    fun `observe emits the live session and every change`() =
        runTest {
            val store = newStore()

            store.observe("https://a.example").test {
                assertNull(awaitItem())
                store.save(session())
                assertEquals(session(), awaitItem())
                store.invalidate("https://a.example")
                assertNull(awaitItem())
            }
        }

    @Test
    fun `a session whose cookies were lost reads as absent`() =
        runTest {
            val store = reopenWithoutCookies({ clock }, listOf(session()))

            assertNull(store.sessionFor("https://a.example"))
        }

    @Test
    fun `a session whose cookies were lost is not observed as live`() =
        runTest {
            val store = reopenWithoutCookies({ clock }, listOf(session()))

            store.observe("https://a.example").test {
                assertNull(awaitItem())
            }
        }

    @Test
    fun `losing the cookies leaves no half session for any site`() =
        runTest {
            val saved = listOf(session(origin = "https://a.example"), session(origin = "https://b.example"))
            val store = reopenWithoutCookies({ clock }, saved)

            assertNull(store.sessionFor("https://a.example"))
            assertNull(store.sessionFor("https://b.example"))
        }

    @Test
    fun `a site whose cookies were lost can be saved again`() =
        runTest {
            val store = reopenWithoutCookies({ clock }, listOf(session()))

            assertIs<Outcome.Success<Unit>>(store.save(session(cookies = "fresh")))

            assertEquals("fresh", store.sessionFor("https://a.example")?.cookieHeader)
        }

    @Test
    fun `a save made from an older read is dropped once a site was forgotten`() =
        runTest {
            val store = newStore()
            val readAt = store.epoch

            store.invalidate("https://a.example")

            assertIs<Outcome.Success<Unit>>(store.saveIfCurrent(session(), readAt))
            assertNull(store.sessionFor("https://a.example"))
        }

    @Test
    fun `a save made from an older read is dropped once every site was forgotten`() =
        runTest {
            val store = newStore()
            val readAt = store.epoch

            store.invalidateAll()
            store.saveIfCurrent(session(), readAt)

            assertNull(store.sessionFor("https://a.example"))
        }

    @Test
    fun `a save made from a read after the forgetting is kept`() =
        runTest {
            val store = newStore()
            store.invalidateAll()

            store.saveIfCurrent(session(), store.epoch)

            assertEquals("cf_clearance=x", store.sessionFor("https://a.example")?.cookieHeader)
        }
}
