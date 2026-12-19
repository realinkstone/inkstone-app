package moe.boundless.data.sources.state

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.SecretKeys
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.contracts.SourceStateStoreContract
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The real state store over a fake platform store. The contract, cap cases included, must pass against it as it does
 * against the fake; the rest is what only the real one decides: where the state lives and what a refusal leaves behind.
 */
class SecretSourceStateStoreTest : SourceStateStoreContract() {
    private val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
    private val secrets = FakeSecretStore()
    private val gated = SwitchableSecretStore(secrets)
    private val errorLog = InMemoryErrorLog()

    override fun newStore(): SourceStateStore = SecretSourceStateStore(secrets, errorLog)

    private fun gatedStore(): SourceStateStore = SecretSourceStateStore(gated, errorLog)

    @Test
    fun `the whole state of a source is one json object under one secret key`() =
        runTest {
            val store = newStore()

            store.store("src", "token", JsonPrimitive("abc"))
            store.store("src", "cursor", JsonPrimitive(7))

            assertEquals(setOf(SecretKeys.state("src")), secrets.values.keys)
            val saved = Json.parseToJsonElement(secrets.values.getValue(SecretKeys.state("src")))
            assertEquals(JsonObject(mapOf("token" to JsonPrimitive("abc"), "cursor" to JsonPrimitive(7))), saved)
        }

    @Test
    fun `a source id that looks like another sources prefix keeps its own key`() =
        runTest {
            val store = newStore()

            store.store("a", "k", JsonPrimitive("one"))
            store.store("ab", "k", JsonPrimitive("two"))
            store.clearFor("a")

            assertNull(store.retrieve("a", "k"))
            assertEquals(JsonPrimitive("two"), store.retrieve("ab", "k"))
        }

    @Test
    fun `a refused write is a failure and writes nothing`() =
        runTest {
            val store = gatedStore()
            store.store("src", "kept", JsonPrimitive("before"))
            gated.refusePut = locked

            val result = store.store("src", "token", JsonPrimitive("abc"))

            assertEquals(Outcome.Failure(locked), result)
            gated.refusePut = null
            assertEquals(JsonPrimitive("before"), store.retrieve("src", "kept"))
            assertNull(store.retrieve("src", "token"))
        }

    @Test
    fun `a refused read fails the write instead of overwriting what it could not see`() =
        runTest {
            val store = gatedStore()
            store.store("src", "kept", JsonPrimitive("before"))
            val saved = secrets.values.getValue(SecretKeys.state("src"))
            gated.refuseGet = locked

            val result = store.store("src", "token", JsonPrimitive("abc"))

            assertEquals(Outcome.Failure(locked), result)
            assertEquals(saved, secrets.values.getValue(SecretKeys.state("src")))
            gated.refuseGet = null
            assertEquals(JsonPrimitive("before"), store.retrieve("src", "kept"))
        }

    @Test
    fun `a refused read answers as absent and is logged`() =
        runTest {
            val store = gatedStore()
            store.store("src", "token", JsonPrimitive("abc"))
            gated.refuseGet = locked

            assertNull(store.retrieve("src", "token"))

            assertEquals(LogLevel.Warning, errorLog.entries.single().level)
            assertTrue("src" in errorLog.entries.single().message)
        }

    @Test
    fun `an object that is not valid json reads as empty and the next write replaces it`() =
        runTest {
            val store = newStore()
            secrets.values[SecretKeys.state("src")] = "{this is not json"

            assertNull(store.retrieve("src", "token"))
            assertIs<Outcome.Success<Unit>>(store.store("src", "token", JsonPrimitive("abc")))

            assertEquals(JsonPrimitive("abc"), store.retrieve("src", "token"))
            assertEquals(
                buildJsonObject { put("token", "abc") },
                Json.parseToJsonElement(secrets.values.getValue(SecretKeys.state("src"))),
            )
        }

    @Test
    fun `a stored value that is json but not an object reads as empty`() =
        runTest {
            val store = newStore()
            secrets.values[SecretKeys.state("src")] = "[1,2,3]"

            assertNull(store.retrieve("src", "0"))
            assertIs<Outcome.Success<Unit>>(store.store("src", "k", JsonPrimitive("v")))
            assertEquals(JsonPrimitive("v"), store.retrieve("src", "k"))
        }

    @Test
    fun `a source that never stored anything reads as empty and logs nothing`() =
        runTest {
            val store = newStore()

            assertNull(store.retrieve("never-stored", "k"))
            assertEquals(emptyList(), errorLog.entries)
        }

    @Test
    fun `two concurrent writes of different keys both survive`() =
        runTest {
            val store = gatedStore()
            gated.yieldInGet = true

            launch { store.store("src", "first", JsonPrimitive("one")) }
            launch { store.store("src", "second", JsonPrimitive("two")) }
            testScheduler.advanceUntilIdle()

            assertEquals(JsonPrimitive("one"), store.retrieve("src", "first"))
            assertEquals(JsonPrimitive("two"), store.retrieve("src", "second"))
        }

    @Test
    fun `a refused clear fails and keeps the values`() =
        runTest {
            val store = gatedStore()
            store.store("src", "token", JsonPrimitive("abc"))
            gated.refuseRemove = locked

            assertEquals(Outcome.Failure(locked), store.clearFor("src"))

            gated.refuseRemove = null
            assertEquals(JsonPrimitive("abc"), store.retrieve("src", "token"))
        }

    @Test
    fun `a stored null reads back as null and the key still counts`() =
        runTest {
            val store = newStore()

            store.store("src", "k", JsonNull)

            assertEquals(JsonNull, store.retrieve("src", "k"))
        }

    @Test
    fun `the cap counts the utf8 bytes of the object and not its characters`() =
        runTest {
            val store = newStore()
            val euro = "€"
            val overhead = stateSizeBytes(mapOf("k" to JsonPrimitive("")))
            val fits = (SourceLimits.MAX_STATE_BYTES - overhead) / euro.encodeToByteArray().size

            assertIs<Outcome.Success<Unit>>(store.store("src", "k", JsonPrimitive(euro.repeat(fits))))
            assertIs<Outcome.Failure>(store.store("src", "k", JsonPrimitive(euro.repeat(fits + 1))))
        }
}
