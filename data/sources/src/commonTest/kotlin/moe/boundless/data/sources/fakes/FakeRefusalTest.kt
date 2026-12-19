package moe.boundless.data.sources.fakes

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The failure switch of each fake behaves like the platform secure store it stands for: it refuses and changes nothing. */
class FakeRefusalTest {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")

    private fun session(origin: String) =
        ChallengeSession(
            origin = origin,
            cookieHeader = "cf_clearance=x",
            userAgent = "Agent/1.0",
            mode = ChallengeMode.CookieBridge,
            solvedAtEpochMillis = 0,
            expiresAtEpochMillis = 10,
        )

    @Test
    fun `a refused session save fails but the session still serves this run`() =
        runTest {
            val store = FakeChallengeSessionStore()
            store.failure = locked

            assertEquals(Outcome.Failure(locked), store.save(session("https://a.example")))

            assertEquals(session("https://a.example"), store.sessionFor("https://a.example"))
        }

    @Test
    fun `a refused session removal fails and forgets nothing`() =
        runTest {
            val store = FakeChallengeSessionStore()
            store.save(session("https://a.example"))
            store.save(session("https://b.example"))
            store.failure = locked

            assertEquals(Outcome.Failure(locked), store.invalidate("https://a.example"))
            assertEquals(Outcome.Failure(locked), store.invalidateAll())

            assertEquals(session("https://a.example"), store.sessionFor("https://a.example"))
            assertEquals(session("https://b.example"), store.sessionFor("https://b.example"))
        }

    @Test
    fun `a refused state clear fails and keeps the values`() =
        runTest {
            val store = FakeSourceStateStore()
            store.store("a", "token", JsonPrimitive("secret"))
            store.failure = locked

            assertEquals(Outcome.Failure(locked), store.clearFor("a"))

            assertEquals(JsonPrimitive("secret"), store.retrieve("a", "token"))
        }

    @Test
    fun `a refused settings clear fails and keeps the values`() =
        runTest {
            val repository = FakeSourceSettingsRepository()
            repository.set("a", "password", "hunter2")
            repository.failure = locked

            assertEquals(Outcome.Failure(locked), repository.clear("a"))

            assertEquals("hunter2", repository.get("a", "password"))
        }

    @Test
    fun `a refused secret write stores nothing`() =
        runTest {
            val store = FakeSecretStore()
            store.failure = locked

            assertEquals(Outcome.Failure(locked), store.put("k", "v"))

            assertEquals(emptyMap(), store.values)
        }

    @Test
    fun `a refused secret removal keeps the values`() =
        runTest {
            val store = FakeSecretStore()
            store.put("source-state/a/token", "secret")
            store.failure = locked

            assertEquals(Outcome.Failure(locked), store.remove("source-state/a/token"))
            assertEquals(Outcome.Failure(locked), store.removeAllWithPrefix("source-state/a/"))

            assertEquals(mapOf("source-state/a/token" to "secret"), store.values)
        }

    @Test
    fun `a fake without a failure switched on never refuses`() =
        runTest {
            val store = FakeChallengeSessionStore()

            assertIs<Outcome.Success<Unit>>(store.save(session("https://a.example")))
            assertIs<Outcome.Success<Unit>>(store.invalidate("https://a.example"))
            assertNull(store.sessionFor("https://a.example"))
        }
}
