package moe.boundless.data.sources.engine.host

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.engine.realTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** `App.createSourceStateManager` through a real script: the state cases of `js_extension_engine_test.dart`. */
class HandlersEndToEndStateTest {
    @Test
    fun `retrieve is undefined for a key never stored`() =
        realTime {
            val engine = HandlerEngineHarness().loadOk()

            assertEquals("""{"session":null}""", engine.call("readState", emptyList()).asText())
        }

    @Test
    fun `a value stored on one call is retrievable on a later call`() =
        realTime {
            val engine = HandlerEngineHarness().loadOk()
            val session = obj("token" to text("abc123"), "expiresAt" to number(999))

            engine.call("storeState", listOf(session))

            assertEquals("""{"session":{"token":"abc123","expiresAt":999}}""", engine.call("readState", emptyList()).asText())
        }

    @Test
    fun `state persists across a fresh engine load for the same source`() =
        realTime {
            val h = HandlerEngineHarness()
            val first = h.loadOk(id = "state-3")
            first.call("storeState", listOf(text("a-real-session-token")))
            first.close()

            val second = h.loadOk(id = "state-3")

            assertEquals("""{"session":"a-real-session-token"}""", second.call("readState", emptyList()).asText())
        }

    @Test
    fun `state for different sources never leaks into each other`() =
        realTime {
            val h = HandlerEngineHarness()
            val a = h.loadOk(id = "state-4a")
            val b = h.loadOk(id = "state-4b")

            a.call("storeState", listOf(text("a")))
            b.call("storeState", listOf(text("b")))

            assertEquals("""{"session":"a"}""", a.call("readState", emptyList()).asText())
            assertEquals("""{"session":"b"}""", b.call("readState", emptyList()).asText())
        }

    @Test
    fun `a stored null reads as undefined`() =
        realTime {
            val engine = HandlerEngineHarness().loadOk()

            engine.call("storeState", listOf(JsonNull))

            assertEquals("""{"session":null}""", engine.call("readState", emptyList()).asText())
        }

    @Test
    fun `a write the store refuses rejects the script with the message of the store`() =
        realTime {
            val h = HandlerEngineHarness()
            h.state.failure = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
            val engine = h.loadOk()

            val result = engine.call("storeState", listOf(text("x")))

            val error = assertIs<Outcome.Failure>(result).error
            assertEquals(AppError.Source("Test Source failed: Secure storage is locked. Unlock the device and try again."), error)
        }

    @Test
    fun `a write over the cap rejects the script with the cap message and keeps what was there`() =
        realTime {
            val h = HandlerEngineHarness()
            val engine = h.loadOk()
            engine.call("storeState", listOf(text("kept")))

            val result = engine.call("storeState", listOf(JsonPrimitive("x".repeat(SourceLimits.MAX_STATE_BYTES))))

            val error = assertIs<Outcome.Failure>(result).error
            assertEquals(AppError.Source("Test Source failed: A source can keep at most 64 KB of state."), error)
            assertEquals("""{"session":"kept"}""", engine.call("readState", emptyList()).asText())
        }
}
