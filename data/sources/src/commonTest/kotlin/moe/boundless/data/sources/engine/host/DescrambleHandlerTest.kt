package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.engine.HostChannels
import moe.boundless.data.sources.engine.HostReply
import moe.boundless.data.sources.engine.SingleDispatcher
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import kotlin.coroutines.CoroutineContext
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `App.descrambleImage`: both ways a source hands over bytes, and that it resolves `{base64}` or `{error}` and never rejects. */
@OptIn(ExperimentalCoroutinesApi::class)
class DescrambleHandlerTest {
    private fun TestScope.handler() = DescrambleHandler(SingleDispatcher(StandardTestDispatcher(testScheduler)))

    private fun payload(
        base64: JsonElement? = null,
        headers: JsonElement? = null,
    ): JsonObject {
        val fields = mutableMapOf<String, JsonElement>("id" to JsonPrimitive(1))
        base64?.let { fields["base64"] = it }
        headers?.let { fields["headers"] = it }
        return JsonObject(fields)
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun base64Of(reply: HostReply): String = ((reply.resolved() as JsonObject)["base64"] as JsonPrimitive).content

    @Test
    fun `the handler listens on the descramble channel`() =
        runTest {
            assertEquals(HostChannels.DESCRAMBLE, handler().channel)
        }

    @Test
    fun `real base64 is decoded and the descrambled bytes come back as base64`() =
        runTest {
            val h = HandlerHarness(descrambler = FakeImageDescrambler { _, _ -> Outcome.Success(bytes(9, 8, 7)) })

            val reply = h.handle(handler(), payload(text("AAEC/w==")))

            assertContentEquals(
                bytes(0, 1, 2, 255),
                h.fakeDescrambler.calls
                    .single()
                    .first,
            )
            assertEquals("CQgH", base64Of(reply))
        }

    @Test
    fun `bytes the descrambler returns untouched come back as the same base64`() =
        runTest {
            val h = HandlerHarness()

            val reply = h.handle(handler(), payload(text("AAEC/w==")))

            assertEquals("AAEC/w==", base64Of(reply))
        }

    @Test
    fun `a byte string with one character per byte is read as those bytes`() =
        runTest {
            val h = HandlerHarness()
            val png = charArrayOf(0x89.toChar(), 'P', 'N', 'G', '\r', '\n', 0x1A.toChar(), '\n', 0.toChar(), 0xFF.toChar()).concatToString()

            h.handle(handler(), payload(text(png)))

            assertContentEquals(
                bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0xFF),
                h.fakeDescrambler.calls
                    .single()
                    .first,
            )
        }

    @Test
    fun `text in the base64 alphabet that does not decode is read as a byte string`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler(), payload(text("abc")))
            h.handle(handler(), payload(text("YQ=")))

            assertContentEquals(bytes(97, 98, 99), h.fakeDescrambler.calls[0].first)
            assertContentEquals(bytes(89, 81, 61), h.fakeDescrambler.calls[1].first)
        }

    @Test
    fun `no base64 field or a null one is empty bytes`() =
        runTest {
            val h = HandlerHarness()

            h.handle(handler(), payload())
            h.handle(handler(), payload(JsonNull))
            h.handle(handler(), payload(text("")))

            assertEquals(listOf(0, 0, 0), h.fakeDescrambler.calls.map { it.first.size })
        }

    @Test
    fun `a base64 field that is not text is an error and the descrambler is not asked`() =
        runTest {
            val h = HandlerHarness()

            val reply = h.handle(handler(), payload(JsonPrimitive(5)))

            assertEquals(errorOf("The image bytes could not be read."), reply.resolved())
            assertEquals(0, h.fakeDescrambler.calls.size)
        }

    @Test
    fun `a character above 255 that is not base64 cannot be a byte`() =
        runTest {
            val h = HandlerHarness()

            val reply = h.handle(handler(), payload(text("pašge")))

            assertEquals(errorOf("The image bytes could not be read."), reply.resolved())
            assertEquals(0, h.fakeDescrambler.calls.size)
        }

    @Test
    fun `header values are made strings and a headers field that is not an object is none`() =
        runTest {
            val h = HandlerHarness()
            val forged =
                obj(
                    "x-enc-seed" to JsonPrimitive(42),
                    "x-scramble-grid" to JsonPrimitive("5x5"),
                    "x-enc-len" to JsonPrimitive(true),
                )

            h.handle(handler(), payload(text("AAEC/w=="), forged))
            h.handle(handler(), payload(text("AAEC/w=="), JsonPrimitive("x")))
            h.handle(handler(), payload(text("AAEC/w==")))

            assertEquals(mapOf("x-enc-seed" to "42", "x-scramble-grid" to "5x5", "x-enc-len" to "true"), h.fakeDescrambler.calls[0].second)
            assertEquals(emptyMap(), h.fakeDescrambler.calls[1].second)
            assertEquals(emptyMap(), h.fakeDescrambler.calls[2].second)
        }

    @Test
    fun `a failure of the descrambler resolves an error with its message`() =
        runTest {
            val h =
                HandlerHarness(
                    descrambler =
                        FakeImageDescrambler { _, _ ->
                            Outcome.Failure(AppError.Parse("Image too small to reassemble a 5x5 tile grid"))
                        },
                )

            val reply = h.handle(handler(), payload(text("AAEC/w==")))

            assertEquals(errorOf("Image too small to reassemble a 5x5 tile grid"), reply.resolved())
        }

    @Test
    fun `a descrambler that throws resolves an error and is recorded`() =
        runTest {
            val h = HandlerHarness(descrambler = FakeImageDescrambler { _, _ -> error("codec crashed") })

            val reply = h.handle(handler(), payload(text("AAEC/w==")))

            assertEquals(errorOf("The image could not be processed."), reply.resolved())
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
        }

    @Test
    fun `cancelling the handler is not swallowed`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val h =
                HandlerHarness(
                    descrambler =
                        object : ImageDescrambler {
                            override suspend fun descramble(
                                bytes: ByteArray,
                                headers: Map<String, String>,
                                recipe: String?,
                            ): Outcome<ByteArray> {
                                gate.await()
                                return Outcome.Success(bytes)
                            }
                        },
                )
            var reply: HostReply? = null
            val job = launch { reply = h.handle(handler(), payload(text("AAEC/w=="))) }
            runCurrent()

            job.cancel()
            runCurrent()

            assertTrue(job.isCancelled)
            assertNull(reply)
        }

    @Test
    fun `the work runs on the default dispatcher and not the io one`() =
        runTest {
            val scheduler = StandardTestDispatcher(testScheduler)
            val io = CountingDispatcher(scheduler)
            val default = CountingDispatcher(scheduler)
            val descramble =
                DescrambleHandler(
                    object : DispatcherProvider {
                        override val io: CoroutineDispatcher = io
                        override val default: CoroutineDispatcher = default
                        override val main: CoroutineDispatcher = scheduler
                    },
                )
            val h = HandlerHarness()

            val job = launch(scheduler) { h.handle(descramble, payload(text("AAEC/w=="))) }
            runCurrent()
            job.join()

            assertEquals(0, io.dispatches)
            assertTrue(default.dispatches > 0)
            assertEquals(1, h.fakeDescrambler.calls.size)
        }

    @Test
    fun `a large image survives the trip`() =
        runTest {
            val h = HandlerHarness()
            val big = ByteArray(1_000_003) { (it * 31).toByte() }
            val encoded = Base64.encode(big)

            val reply = h.handle(handler(), payload(text(encoded)))

            assertContentEquals(
                big,
                h.fakeDescrambler.calls
                    .single()
                    .first,
            )
            assertEquals(encoded, base64Of(reply))
        }

    private class CountingDispatcher(
        private val inner: CoroutineDispatcher,
    ) : CoroutineDispatcher() {
        var dispatches = 0
            private set

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            dispatches++
            inner.dispatch(context, block)
        }
    }
}
