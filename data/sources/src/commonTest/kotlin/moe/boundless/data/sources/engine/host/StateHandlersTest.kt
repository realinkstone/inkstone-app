package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostErrorKind
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.state.stateTooLarge
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** `state.store` and `state.retrieve`: a source's own persistent state, kept per source in the secret backed store. */
class StateHandlersTest {
    private val store = StateStoreHandler()
    private val retrieve = StateRetrieveHandler()

    private suspend fun HandlerHarness.put(
        key: String,
        value: JsonElement?,
    ): HostReply {
        val fields = mutableMapOf<String, JsonElement>("id" to JsonPrimitive(1), "key" to JsonPrimitive(key))
        value?.let { fields["value"] = it }
        return handle(store, JsonObject(fields))
    }

    private suspend fun HandlerHarness.get(key: String): JsonElement? =
        handle(
            retrieve,
            obj(
                "id" to JsonPrimitive(1),
                "key" to JsonPrimitive(key),
            ),
        ).resolved()

    @Test
    fun `the handlers listen on the state channels`() {
        assertEquals(HostChannels.STATE_STORE, store.channel)
        assertEquals(HostChannels.STATE_RETRIEVE, retrieve.channel)
    }

    @Test
    fun `retrieve is undefined for a key never stored`() =
        runTest {
            assertNull(HandlerHarness().get("session"))
        }

    @Test
    fun `a stored value is resolved as undefined and retrievable on a later call`() =
        runTest {
            val h = HandlerHarness()
            val session = obj("token" to JsonPrimitive("abc123"), "expiresAt" to JsonPrimitive(999))

            assertNull(h.put("session", session).resolved())

            assertEquals(session, h.get("session"))
        }

    @Test
    fun `any JSON value round trips`() =
        runTest {
            val h = HandlerHarness()
            val values =
                listOf(
                    JsonPrimitive("t"),
                    JsonPrimitive(1.5),
                    JsonPrimitive(false),
                    JsonArray(
                        listOf(
                            JsonPrimitive(1),
                            obj("a" to JsonPrimitive("b")),
                        ),
                    ),
                )

            for ((index, value) in values.withIndex()) h.put("k$index", value)

            assertEquals(values, values.indices.map { h.get("k$it") })
        }

    @Test
    fun `storing again replaces the value`() =
        runTest {
            val h = HandlerHarness()

            h.put("session", JsonPrimitive("old"))
            h.put("session", JsonPrimitive("new"))

            assertEquals(JsonPrimitive("new"), h.get("session"))
        }

    @Test
    fun `a stored null and a stored nothing both read as undefined`() =
        runTest {
            val h = HandlerHarness()

            h.put("a", JsonNull)
            h.put("b", null)

            assertNull(h.get("a"))
            assertNull(h.get("b"))
            assertEquals(JsonNull, h.fakeState.retrieve("ext", "b"))
        }

    @Test
    fun `state of different sources never leaks into each other`() =
        runTest {
            val a = HandlerHarness(sourceId = "a")
            val b = HandlerHarness(state = a.state, sourceId = "b")

            a.put("session", JsonPrimitive("a"))
            b.put("session", JsonPrimitive("b"))

            assertEquals(JsonPrimitive("a"), a.get("session"))
            assertEquals(JsonPrimitive("b"), b.get("session"))
        }

    @Test
    fun `state outlives the engine that stored it`() =
        runTest {
            val first = HandlerHarness()
            first.put("session", JsonPrimitive("a-real-session-token"))

            val second = first.anotherEngine()

            assertEquals(JsonPrimitive("a-real-session-token"), second.get("session"))
        }

    @Test
    fun `a refusal by the store rejects as source with the message of the store and writes nothing`() =
        runTest {
            val h = HandlerHarness()
            h.fakeState.failure = AppError.Storage("Secure storage is locked. Unlock the device and try again.")

            val reply = h.put("session", JsonPrimitive("x"))

            assertRejected(HostErrorKind.Source, "Secure storage is locked. Unlock the device and try again.", reply)
            h.fakeState.failure = null
            assertNull(h.get("session"))
        }

    @Test
    fun `a write over the cap rejects as source with the cap message and writes nothing`() =
        runTest {
            val h = HandlerHarness()
            h.put("small", JsonPrimitive("kept"))

            val reply = h.put("big", JsonPrimitive("x".repeat(SourceLimits.MAX_STATE_BYTES)))

            assertRejected(HostErrorKind.Source, stateTooLarge().message, reply)
            assertNull(h.get("big"))
            assertEquals(JsonPrimitive("kept"), h.get("small"))
        }

    @Test
    fun `a write that fits exactly is stored`() =
        runTest {
            val h = HandlerHarness()
            val overhead = """{"k":""}""".length
            val value = "x".repeat(SourceLimits.MAX_STATE_BYTES - overhead)

            assertNull(h.put("k", JsonPrimitive(value)).resolved())
            assertEquals(JsonPrimitive(value), h.get("k"))
            assertRejected(HostErrorKind.Source, stateTooLarge().message, h.put("k2", JsonPrimitive("y")))
        }

    @Test
    fun `a key that is not text cannot be stored and reads as undefined`() =
        runTest {
            val h = HandlerHarness()

            val numeric = h.handle(store, obj("id" to JsonPrimitive(1), "key" to JsonPrimitive(5), "value" to JsonPrimitive("x")))
            val missing = h.handle(store, obj("id" to JsonPrimitive(1), "value" to JsonPrimitive("x")))
            val read = h.handle(retrieve, obj("id" to JsonPrimitive(1), "key" to JsonPrimitive(5)))

            assertRejected(HostErrorKind.Source, "A state key must be text.", numeric)
            assertRejected(HostErrorKind.Source, "A state key must be text.", missing)
            assertNull(read.resolved())
        }

    @Test
    fun `a store that throws is answered per channel and recorded`() =
        runTest {
            val broken =
                object : SourceStateStore {
                    override suspend fun store(
                        sourceId: String,
                        key: String,
                        value: JsonElement,
                    ): Outcome<Unit> = error("disk gone")

                    override suspend fun retrieve(
                        sourceId: String,
                        key: String,
                    ): JsonElement? = error("disk gone")

                    override suspend fun clearFor(sourceId: String): Outcome<Unit> = error("disk gone")
                }
            val h = HandlerHarness(state = broken)

            assertRejected(HostErrorKind.Source, "The app could not complete the request.", h.put("k", JsonPrimitive(1)))
            assertNull(h.get("k"))
            assertEquals(listOf(LogLevel.Warning, LogLevel.Warning), h.log.entries.map { it.level })
        }
}
