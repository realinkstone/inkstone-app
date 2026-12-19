package moe.boundless.data.sources.images

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.tracing.NoTracer
import moe.boundless.data.sources.descramble.ImageDescrambler
import moe.boundless.data.sources.fakes.FakeImageDescrambler
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultImageDescrambleGatewayTest {
    private val dispatchers = CountingDispatchers()
    private val tracer = RecordingTracer()

    private fun gateway(descrambler: ImageDescrambler) = DefaultImageDescrambleGateway(descrambler, dispatchers, tracer)

    @Test
    fun `the gateway runs on the default dispatcher only`() =
        runTest {
            var seen: Any? = null
            val descrambler =
                object : ImageDescrambler {
                    override suspend fun descramble(
                        bytes: ByteArray,
                        headers: Map<String, String>,
                        recipe: String?,
                    ): Outcome<ByteArray> {
                        seen = currentCoroutineContext()[ContinuationInterceptor]
                        return Outcome.Success(bytes)
                    }
                }

            gateway(descrambler).descramble(byteArrayOf(1), emptyMap())

            assertSame(dispatchers.default, seen)
            assertTrue(dispatchers.default.dispatched > 0)
            assertEquals(0, dispatchers.io.dispatched)
            assertEquals(0, dispatchers.main.dispatched)
        }

    @Test
    fun `the bytes and the response headers reach the descrambler`() =
        runTest {
            val descrambler = FakeImageDescrambler()
            val headers = mapOf("x-scramble-grid" to "5x5", "X-Scramble-Seed" to "9")

            gateway(descrambler).descramble(byteArrayOf(1, 2, 3), headers)

            val call = descrambler.calls.single()
            assertContentEquals(byteArrayOf(1, 2, 3), call.first)
            assertEquals(headers, call.second)
        }

    @Test
    fun `a success comes back with the bytes the descrambler returned`() =
        runTest {
            val descrambler = FakeImageDescrambler { _, _ -> Outcome.Success(byteArrayOf(9, 8)) }

            val outcome = gateway(descrambler).descramble(byteArrayOf(1), emptyMap())

            assertContentEquals(byteArrayOf(9, 8), (outcome as Outcome.Success).value)
        }

    @Test
    fun `a failure comes back unchanged`() =
        runTest {
            val failure = Outcome.Failure(AppError.Parse("Failed to decode image for tile descrambling"))
            val descrambler = FakeImageDescrambler { _, _ -> failure }

            val outcome = gateway(descrambler).descramble(byteArrayOf(1), emptyMap())

            assertSame(failure, outcome)
        }

    @Test
    fun `the span wraps the descrambling`() =
        runTest {
            val descrambler =
                FakeImageDescrambler { bytes, _ ->
                    tracer.events += "descramble"
                    Outcome.Success(bytes)
                }

            gateway(descrambler).descramble(byteArrayOf(1), emptyMap())

            assertEquals(listOf("begin image.descramble", "descramble", "end image.descramble"), tracer.events)
        }

    @Test
    fun `the span ends when the descrambler returns a failure`() =
        runTest {
            val descrambler = FakeImageDescrambler { _, _ -> Outcome.Failure(AppError.Parse("bad")) }

            gateway(descrambler).descramble(byteArrayOf(1), emptyMap())

            assertEquals(listOf("begin image.descramble", "end image.descramble"), tracer.events)
        }

    @Test
    fun `the span ends when the caller gives up`() =
        runTest {
            val hold = CompletableDeferred<Unit>()
            val descrambler =
                object : ImageDescrambler {
                    override suspend fun descramble(
                        bytes: ByteArray,
                        headers: Map<String, String>,
                        recipe: String?,
                    ): Outcome<ByteArray> {
                        tracer.events += "descramble"
                        hold.await()
                        return Outcome.Success(bytes)
                    }
                }

            val job = launch { gateway(descrambler).descramble(byteArrayOf(1), emptyMap()) }
            advanceUntilIdle()
            assertEquals(listOf("begin image.descramble", "descramble"), tracer.events)
            job.cancel()
            advanceUntilIdle()

            assertEquals(listOf("begin image.descramble", "descramble", "end image.descramble"), tracer.events)
        }

    @Test
    fun `the silent tracer costs nothing`() =
        runTest {
            val quiet = DefaultImageDescrambleGateway(FakeImageDescrambler(), InlineDispatchers, NoTracer)

            val outcome = quiet.descramble(byteArrayOf(4), emptyMap())

            assertContentEquals(byteArrayOf(4), (outcome as Outcome.Success).value)
        }
}
