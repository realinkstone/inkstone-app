package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SecretKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val A = "https://a.example"
private const val B = "https://b.example"

/** What the store does when the secure store refuses, and what the removals leave behind. */
class SqlChallengeSessionStoreRefusalTest {
    private val fixture = SqlStoreFixture()
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")

    @Test
    fun `a refused save fails with storage and writes no row`() =
        runTest {
            val store = fixture.open()
            fixture.secrets.failure = locked

            assertEquals(Outcome.Failure(locked), store.save(fixture.session()))

            assertTrue(fixture.rows().isEmpty())
            assertTrue(fixture.secrets.values.isEmpty())
        }

    @Test
    fun `a refused save still serves this run`() =
        runTest {
            val store = fixture.open()
            fixture.secrets.failure = locked

            store.save(fixture.session())

            assertEquals(fixture.session(), store.sessionFor(A))
        }

    @Test
    fun `a refused save is not found after a relaunch`() =
        runTest {
            fixture.secrets.failure = locked
            fixture.open().save(fixture.session())
            fixture.secrets.failure = null

            assertNull(fixture.open().sessionFor(A))
        }

    @Test
    fun `a refused save leaves the earlier row and cookies as they were`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session(cookies = "old", agent = "Old/1"))
            fixture.secrets.failure = locked

            store.save(fixture.session(cookies = "new", agent = "New/2"))
            fixture.secrets.failure = null

            assertEquals("Old/1", fixture.rowOf(A)?.get(1))
            assertEquals("old", fixture.secrets.values[SecretKeys.sessionCookies(A)])
        }

    @Test
    fun `a refused invalidate fails and changes nothing`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session())
            fixture.secrets.failure = locked

            assertEquals(Outcome.Failure(locked), store.invalidate(A))

            assertEquals(fixture.session(), store.sessionFor(A))
            fixture.secrets.failure = null
            assertEquals(1, fixture.rows().size)
            assertEquals("cf_clearance=x", fixture.secrets.values[SecretKeys.sessionCookies(A)])
            assertEquals(fixture.session(), fixture.open().sessionFor(A))
        }

    @Test
    fun `calling invalidate again after the store recovers finishes the job`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session())
            fixture.secrets.failure = locked
            store.invalidate(A)
            fixture.secrets.failure = null

            assertIs<Outcome.Success<Unit>>(store.invalidate(A))

            assertNull(store.sessionFor(A))
            assertTrue(fixture.rows().isEmpty())
            assertTrue(fixture.secrets.values.isEmpty())
        }

    @Test
    fun `a refused invalidateAll fails and changes nothing in any of the three places`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session(origin = A))
            store.save(fixture.session(origin = B, cookies = "b=1"))
            fixture.secrets.failure = locked

            assertEquals(Outcome.Failure(locked), store.invalidateAll())

            fixture.secrets.failure = null
            assertEquals(A, store.sessionFor(A)?.origin)
            assertEquals(B, store.sessionFor(B)?.origin)
            assertEquals(2, fixture.rows().size)
            assertEquals(2, fixture.secrets.values.size)
        }

    @Test
    fun `invalidateAll empties the cookies the rows and the memory`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session(origin = A))
            store.save(fixture.session(origin = B, cookies = "b=1"))

            assertIs<Outcome.Success<Unit>>(store.invalidateAll())

            assertTrue(fixture.secrets.values.isEmpty())
            assertTrue(fixture.rows().isEmpty())
            assertNull(store.sessionFor(A))
            assertNull(store.sessionFor(B))
            assertNull(fixture.open().sessionFor(A))
        }

    @Test
    fun `invalidateAll removes cookies that no row points to`() =
        runTest {
            fixture.secrets.put(SecretKeys.sessionCookies("https://stray.example"), "stray=1")
            fixture.secrets.put("source-state/keep", "{}")

            fixture.open().invalidateAll()

            assertEquals(setOf("source-state/keep"), fixture.secrets.values.keys)
        }

    @Test
    fun `invalidate removes one sites cookies row and memory entry and no other`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session(origin = A))
            store.save(fixture.session(origin = B, cookies = "b=1"))

            store.invalidate(A)

            assertNull(store.sessionFor(A))
            assertNull(fixture.rowOf(A))
            assertEquals(setOf(SecretKeys.sessionCookies(B)), fixture.secrets.values.keys)
            assertEquals("b=1", fixture.open().sessionFor(B)?.cookieHeader)
        }

    @Test
    fun `a site forgotten and saved again is found again`() =
        runTest {
            val store = fixture.open()
            store.save(fixture.session())
            store.invalidate(A)

            store.save(fixture.session(cookies = "again"))

            assertEquals("again", store.sessionFor(A)?.cookieHeader)
            assertEquals("again", fixture.open().sessionFor(A)?.cookieHeader)
        }
}
