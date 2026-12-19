package moe.boundless.data.sources.engine

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** How the engine hands a message to a host channel handler and answers the script with its reply. */
@OptIn(ExperimentalCoroutinesApi::class)
class JsSourceEngineHandlersTest {
    @Test
    fun `a handler reply resolves the script with the value`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Resolve(obj("status" to JsonPrimitive(200))) }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(4))

            callOnce(h.loadOk())

            assertEquals(listOf("""__settle(4, true, {"status":200})"""), h.js.settles)
        }

    @Test
    fun `a null value resolves the script with undefined`() =
        runTest {
            val handler = LambdaHandler(HostChannels.STATE_RETRIEVE) { _, _ -> HostReply.Resolve(null) }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.STATE_RETRIEVE to request(4))

            callOnce(h.loadOk())

            assertEquals(listOf("__settle(4, true, undefined)"), h.js.settles)
        }

    @Test
    fun `a json null resolves the script with null`() =
        runTest {
            val handler = LambdaHandler(HostChannels.STATE_RETRIEVE) { _, _ -> HostReply.Resolve(JsonNull) }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.STATE_RETRIEVE to request(4))

            callOnce(h.loadOk())

            assertEquals(listOf("__settle(4, true, null)"), h.js.settles)
        }

    @Test
    fun `a rejection reaches the script as a plain object with its kind and origin`() =
        runTest {
            val handler =
                LambdaHandler(HostChannels.REQUEST) { _, _ ->
                    HostReply.Reject(HostErrorKind.Challenge, "Could not load.", "https://allowed.example")
                }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(9))

            callOnce(h.loadOk())

            assertEquals(
                listOf("""__settle(9, false, {"message":"Could not load.","kind":"challenge","origin":"https://allowed.example"})"""),
                h.js.settles,
            )
        }

    @Test
    fun `a rejection without an origin leaves the origin out`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Reject(HostErrorKind.NotFound, "Gone.") }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(2))

            callOnce(h.loadOk())

            assertEquals(listOf("""__settle(2, false, {"message":"Gone.","kind":"notFound"})"""), h.js.settles)
        }

    @Test
    fun `a message text with quotes and line breaks is written as a JSON string`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Reject(HostErrorKind.Source, "say \"hi\"\nnow") }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(2))

            callOnce(h.loadOk())

            assertEquals(listOf("""__settle(2, false, {"message":"say \"hi\"\nnow","kind":"source"})"""), h.js.settles)
        }

    @Test
    fun `a channel with no reply sends nothing back`() =
        runTest {
            val handler = LambdaHandler(HostChannels.RATE_LIMIT) { _, _ -> HostReply.None }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.RATE_LIMIT to obj("requestsPerSecond" to JsonPrimitive(2)))

            callOnce(h.loadOk())

            assertEquals(1, handler.payloads.size)
            assertEquals(emptyList(), h.js.settles)
        }

    @Test
    fun `a reply to a message with no usable id is dropped`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Resolve(JsonPrimitive(1)) }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(
                HostChannels.REQUEST to obj(),
                HostChannels.REQUEST to obj("id" to JsonPrimitive("1); evil(")),
                HostChannels.REQUEST to obj("id" to JsonPrimitive("5")),
                HostChannels.REQUEST to obj("id" to JsonPrimitive(1.5)),
            )

            callOnce(h.loadOk())

            assertEquals(4, handler.payloads.size)
            assertEquals(emptyList(), h.js.settles)
        }

    @Test
    fun `a message on a channel nobody handles is ignored`() =
        runTest {
            val h = EngineHarness(this)
            h.scriptSends("unknown" to request(1))

            callOnce(h.loadOk())

            assertEquals(emptyList(), h.js.settles)
        }

    @Test
    fun `a message whose payload is not an object is dropped`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> HostReply.Resolve(JsonPrimitive(1)) }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.js.onInvoke = {
                h.js.sendRaw("""{"c":"request","p":5}""")
                h.js.sendRaw("""{"c":5,"p":{"id":1}}""")
                h.js.sendRaw("""[1,2]""")
                h.js.returned(it.callId, null)
            }

            callOnce(h.loadOk())

            assertEquals(emptyList(), handler.payloads)
        }

    @Test
    fun `a handler that breaks its promise not to throw rejects the script and is logged`() =
        runTest {
            val handler = LambdaHandler(HostChannels.REQUEST) { _, _ -> error("handler bug") }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(6))

            callOnce(h.loadOk())

            assertEquals(
                listOf("""__settle(6, false, {"message":"The app could not complete the request.","kind":"source"})"""),
                h.js.settles,
            )
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
        }

    @Test
    fun `handlers run concurrently so a slow one never blocks another`() =
        runTest {
            val slow = LambdaHandler(HostChannels.REQUEST) { _, _ -> awaitCancellation() }
            val fast = LambdaHandler(HostChannels.STATE_RETRIEVE) { _, _ -> HostReply.Resolve(JsonPrimitive("quick")) }
            val h = EngineHarness(this, handlers = listOf(slow, fast))
            h.scriptSends(HostChannels.REQUEST to request(1), HostChannels.STATE_RETRIEVE to request(2))

            callOnce(h.loadOk())

            assertEquals(listOf("""__settle(2, true, "quick")"""), h.js.settles)
        }

    @Test
    fun `the context a handler gets names the source and carries the services`() =
        runTest {
            var seen: HostContext? = null
            val handler =
                LambdaHandler(HostChannels.REQUEST) { _, context ->
                    seen = context
                    HostReply.None
                }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(1))

            callOnce(h.loadOk())

            assertEquals("ext", seen?.sourceId)
            assertEquals("Ext Source", seen?.sourceName)
            assertEquals(h.http, seen?.services?.http)
        }

    @Test
    fun `known headers recorded by a handler are read back through the engine`() =
        runTest {
            val handler =
                LambdaHandler(HostChannels.REQUEST) { _, context ->
                    context.knownHeaders.record("https://a.example", mapOf("Authorization" to "Basic abc"))
                    HostReply.None
                }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(HostChannels.REQUEST to request(1))
            val engine = h.loadOk()

            callOnce(engine)

            assertEquals(mapOf("Authorization" to "Basic abc"), engine.knownHeaders("https://a.example"))
            assertNull(engine.knownHeaders("https://b.example"))
        }

    @Test
    fun `one engine runs at most sixteen handlers at once`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            var running = 0
            var most = 0
            val handler =
                LambdaHandler(HostChannels.REQUEST) { _, _ ->
                    running++
                    most = maxOf(most, running)
                    gate.await()
                    running--
                    HostReply.Resolve(null)
                }
            val h = EngineHarness(this, handlers = listOf(handler))
            h.scriptSends(*Array(24) { HostChannels.REQUEST to request(it + 1) })

            callOnce(h.loadOk())

            assertEquals(16, most)
            gate.complete(Unit)
            runCurrent()
            assertEquals(24, handler.payloads.size)
            assertEquals(24, h.js.settles.size)
        }
}
