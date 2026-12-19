package moe.boundless.data.sources.engine

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CallRegistryTest {
    @Test
    fun `each admitted call gets its own id`() =
        runTest {
            val registry = CallRegistry()

            val first = assertNotNull(registry.admit())
            val second = assertNotNull(registry.admit())

            assertNotEquals(first.id, second.id)
        }

    @Test
    fun `a settlement completes the call it names and no other`() =
        runTest {
            val registry = CallRegistry()
            val first = assertNotNull(registry.admit())
            val second = assertNotNull(registry.admit())

            registry.settle(second.id, CallSettlement.Returned("2"))

            assertTrue(second.result.isCompleted)
            assertFalse(first.result.isCompleted)
            assertEquals(CallSettlement.Returned("2"), second.result.await())
        }

    @Test
    fun `a settlement for a call that ended is dropped`() =
        runTest {
            val registry = CallRegistry()
            val call = assertNotNull(registry.admit())
            registry.finish(call.id)

            registry.settle(call.id, CallSettlement.Returned("1"))

            assertFalse(call.result.isCompleted)
        }

    @Test
    fun `a closing registry admits no new call`() =
        runTest {
            val registry = CallRegistry()
            registry.requestClose()

            assertNull(registry.admit())
            assertTrue(registry.isClosing())
        }

    @Test
    fun `an idle registry is released by the close request`() =
        runTest {
            assertTrue(CallRegistry().requestClose())
        }

    @Test
    fun `a busy registry is released by the last call to finish`() =
        runTest {
            val registry = CallRegistry()
            val first = assertNotNull(registry.admit())
            val second = assertNotNull(registry.admit())

            assertFalse(registry.requestClose())
            assertFalse(registry.finish(first.id))
            assertTrue(registry.finish(second.id))
        }

    @Test
    fun `release is handed out once`() =
        runTest {
            val registry = CallRegistry()
            val call = assertNotNull(registry.admit())
            registry.requestClose()
            assertTrue(registry.finish(call.id))

            assertFalse(registry.requestClose())
        }

    @Test
    fun `a call that finishes on an open registry releases nothing`() =
        runTest {
            val registry = CallRegistry()
            val call = assertNotNull(registry.admit())

            assertFalse(registry.finish(call.id))
        }

    @Test
    fun `a settle message reads the result and the failure fields`() {
        val returned =
            CallSettlement.from(
                obj(
                    "callId" to text("x"),
                    "ok" to kotlinx.serialization.json.JsonPrimitive(true),
                    "json" to text("[1]"),
                ),
            )
        val noJson = CallSettlement.from(obj("ok" to kotlinx.serialization.json.JsonPrimitive(true)))
        val threw =
            CallSettlement.from(
                obj(
                    "ok" to kotlinx.serialization.json.JsonPrimitive(false),
                    "message" to text("m"),
                    "stack" to text("s"),
                    "kind" to text("blocked"),
                    "origin" to text("https://a.example"),
                ),
            )

        assertEquals(CallSettlement.Returned("[1]"), returned)
        assertEquals(CallSettlement.Returned(null), noJson)
        assertEquals(CallSettlement.Threw("m", "s", "blocked", "https://a.example"), threw)
    }
}
