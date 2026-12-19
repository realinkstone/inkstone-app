package moe.boundless.data.sources.descramble

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Descrambling is CPU bound, so it has to land on the default dispatcher and leave io and main alone. */
class DescrambleDispatcherTest {
    private class RecordingDispatcher : CoroutineDispatcher() {
        var dispatched = 0

        override fun dispatch(
            context: CoroutineContext,
            block: Runnable,
        ) {
            dispatched++
            block.run()
        }
    }

    private val io = RecordingDispatcher()
    private val default = RecordingDispatcher()
    private val main = RecordingDispatcher()
    private val dispatchers =
        object : DispatcherProvider {
            override val io: CoroutineDispatcher = this@DescrambleDispatcherTest.io
            override val default: CoroutineDispatcher = this@DescrambleDispatcherTest.default
            override val main: CoroutineDispatcher = this@DescrambleDispatcherTest.main
        }
    private val codec = FakeRasterCodec()
    private val descrambler = DefaultImageDescrambler(codec, dispatchers)

    @Test
    fun `a tile descramble runs on the default dispatcher only`() =
        runTest {
            val input = codec.encode(labelledRaster(50, 50))
            descrambler.descramble(input, mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5"))
            assertTrue(default.dispatched > 0)
            assertEquals(0, io.dispatched)
            assertEquals(0, main.dispatched)
        }

    @Test
    fun `a byte level decode runs on the default dispatcher only`() =
        runTest {
            descrambler.descramble(unsignedBytes(1, 2, 3, 4), mapOf("x-enc-seed" to "7", "x-enc-len" to "4"))
            assertTrue(default.dispatched > 0)
            assertEquals(0, io.dispatched)
            assertEquals(0, main.dispatched)
        }
}
