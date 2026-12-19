package moe.boundless.data.sources.contracts

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.state.stateSizeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ports `source_state_store_test.dart` and adds the size cap. Every [SourceStateStore] must pass it. What a refusing
 * secure store does is tested per implementation.
 */
abstract class SourceStateStoreContract {
    internal abstract fun newStore(): SourceStateStore

    @Test
    fun `retrieve is null for a key never stored`() =
        runTest {
            assertNull(newStore().retrieve("ext-a", "sessionToken"))
        }

    @Test
    fun `a stored string comes back`() =
        runTest {
            val store = newStore()

            store.store("ext-b", "sessionToken", JsonPrimitive("abc123"))

            assertEquals(JsonPrimitive("abc123"), store.retrieve("ext-b", "sessionToken"))
        }

    @Test
    fun `a stored json object comes back whole`() =
        runTest {
            val store = newStore()
            val session: JsonObject =
                buildJsonObject {
                    put("token", "abc")
                    put("expiresAt", 12345)
                }

            store.store("ext-c", "session", session)

            assertEquals(session, store.retrieve("ext-c", "session"))
        }

    @Test
    fun `storing again replaces the value`() =
        runTest {
            val store = newStore()

            store.store("ext-d", "k", JsonPrimitive("one"))
            store.store("ext-d", "k", JsonPrimitive("two"))

            assertEquals(JsonPrimitive("two"), store.retrieve("ext-d", "k"))
        }

    @Test
    fun `state for different sources never leaks into each other`() =
        runTest {
            val store = newStore()

            store.store("ext-e1", "k", JsonPrimitive("v1"))
            store.store("ext-e2", "k", JsonPrimitive("v2"))

            assertEquals(JsonPrimitive("v1"), store.retrieve("ext-e1", "k"))
            assertEquals(JsonPrimitive("v2"), store.retrieve("ext-e2", "k"))
        }

    @Test
    fun `clearFor drops every key for that source and none for another`() =
        runTest {
            val store = newStore()
            store.store("ext-f1", "a", JsonPrimitive("1"))
            store.store("ext-f1", "b", JsonPrimitive("2"))
            store.store("ext-f2", "a", JsonPrimitive("keep"))

            assertIs<Outcome.Success<Unit>>(store.clearFor("ext-f1"))

            assertNull(store.retrieve("ext-f1", "a"))
            assertNull(store.retrieve("ext-f1", "b"))
            assertEquals(JsonPrimitive("keep"), store.retrieve("ext-f2", "a"))
        }

    @Test
    fun `clearFor succeeds for a source that stored nothing`() =
        runTest {
            assertIs<Outcome.Success<Unit>>(newStore().clearFor("ext-never"))
        }

    /** A string value such that a state holding only [key] with it is exactly [bytes] long in UTF-8. */
    private fun valueFillingStateTo(
        key: String,
        bytes: Int,
    ): JsonPrimitive {
        val overhead = stateSizeBytes(mapOf(key to JsonPrimitive("")))
        return JsonPrimitive("x".repeat(bytes - overhead))
    }

    @Test
    fun `a state that exactly fills the cap is kept`() =
        runTest {
            val store = newStore()
            val full = valueFillingStateTo("k", SourceLimits.MAX_STATE_BYTES)

            assertIs<Outcome.Success<Unit>>(store.store("cap-a", "k", full))

            assertEquals(full, store.retrieve("cap-a", "k"))
        }

    @Test
    fun `a value that alone passes the cap is refused and nothing is stored`() =
        runTest {
            val store = newStore()
            val tooBig = valueFillingStateTo("k", SourceLimits.MAX_STATE_BYTES + 1)

            val result = store.store("cap-b", "k", tooBig)

            assertIs<AppError.InvalidInput>(assertIs<Outcome.Failure>(result).error)
            assertNull(store.retrieve("cap-b", "k"))
        }

    @Test
    fun `a write that pushes the whole state over the cap is refused and keeps what was stored`() =
        runTest {
            val store = newStore()
            store.store("cap-c", "first", JsonPrimitive("kept"))
            val nearlyFull = valueFillingStateTo("second", SourceLimits.MAX_STATE_BYTES - 5)

            val result = store.store("cap-c", "second", nearlyFull)

            assertIs<AppError.InvalidInput>(assertIs<Outcome.Failure>(result).error)
            assertEquals(JsonPrimitive("kept"), store.retrieve("cap-c", "first"))
            assertNull(store.retrieve("cap-c", "second"))
        }

    @Test
    fun `many small keys count towards the same cap`() =
        runTest {
            val store = newStore()
            val chunk = JsonPrimitive("y".repeat(1_000))
            var refused = false

            for (i in 0 until 200) {
                if (store.store("cap-d", "key$i", chunk) is Outcome.Failure) {
                    refused = true
                    break
                }
            }

            assertTrue(refused)
        }

    @Test
    fun `replacing a value with a smaller one fits where the old one did`() =
        runTest {
            val store = newStore()
            store.store("cap-e", "k", valueFillingStateTo("k", SourceLimits.MAX_STATE_BYTES))

            assertIs<Outcome.Success<Unit>>(store.store("cap-e", "k", JsonPrimitive("small")))

            assertEquals(JsonPrimitive("small"), store.retrieve("cap-e", "k"))
        }

    @Test
    fun `one sources full state does not limit another source`() =
        runTest {
            val store = newStore()
            store.store("cap-f1", "k", valueFillingStateTo("k", SourceLimits.MAX_STATE_BYTES))

            assertIs<Outcome.Success<Unit>>(store.store("cap-f2", "k", JsonPrimitive("fine")))
        }

    @Test
    fun `clearing a full state makes room again`() =
        runTest {
            val store = newStore()
            store.store("cap-g", "k", valueFillingStateTo("k", SourceLimits.MAX_STATE_BYTES))
            store.clearFor("cap-g")

            assertIs<Outcome.Success<Unit>>(store.store("cap-g", "k", valueFillingStateTo("k", SourceLimits.MAX_STATE_BYTES)))
        }
}
