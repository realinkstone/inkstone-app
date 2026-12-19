package moe.boundless.data.sources.descramble

import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** How a descramble that was asked for can fail or be given up, with the fake codec standing in for the platform. */
class DescramblerFailureTest {
    private val codec = FakeRasterCodec()
    private val descrambler = DefaultImageDescrambler(codec, DescrambleTestDispatchers)
    private val scrambleHeaders = mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "5")

    @Test
    fun `bytes the codec cannot decode fail with the Dart message`() =
        runTest {
            val failure = assertIs<Outcome.Failure>(descrambler.descramble(unsignedBytes(1, 2, 3), scrambleHeaders))
            assertEquals(AppError.Parse("Failed to decode image for tile descrambling"), failure.error)
        }

    @Test
    fun `empty bytes fail to decode`() =
        runTest {
            val failure = assertIs<Outcome.Failure>(descrambler.descramble(ByteArray(0), scrambleHeaders))
            assertEquals("Failed to decode image for tile descrambling", failure.error.message)
        }

    @Test
    fun `a picture under 5 pixels fails with the Dart message`() =
        runTest {
            val input = codec.encode(labelledRaster(4, 100))
            val failure = assertIs<Outcome.Failure>(descrambler.descramble(input, scrambleHeaders))
            assertEquals(AppError.Parse("Image too small to reassemble a 5x5 tile grid"), failure.error)
            assertEquals(0, codec.qualities.size)
        }

    @Test
    fun `a codec that cannot encode fails instead of returning the scrambled picture`() =
        runTest {
            codec.failEncode = true
            val input = codec.encode(labelledRaster(50, 50))
            val failure = assertIs<Outcome.Failure>(descrambler.descramble(input, scrambleHeaders))
            assertEquals(AppError.Parse("The descrambled image could not be encoded."), failure.error)
        }

    @Test
    fun `a call that is already cancelled throws and does no work`() =
        runTest {
            val input = codec.encode(labelledRaster(50, 50))
            val cancelled = Job().apply { cancel() }
            assertFailsWith<CancellationException> {
                withContext(cancelled) { descrambler.descramble(input, scrambleHeaders) }
            }
            assertEquals(0, codec.decodedBytes.size)
        }

    @Test
    fun `a call cancelled while decoding does not encode`() =
        runTest {
            val input = codec.encode(labelledRaster(50, 50))
            val job = Job()
            codec.afterDecode = { job.cancel() }
            assertFailsWith<CancellationException> {
                withContext(job) { descrambler.descramble(input, scrambleHeaders) }
            }
            assertEquals(1, codec.decodedBytes.size)
            assertEquals(0, codec.qualities.size)
        }

    @Test
    fun `a layer one only request returns without asking the codec`() =
        runTest {
            val input = unsignedBytes(9, 8, 7, 6)
            val result = assertIs<Outcome.Success<ByteArray>>(descrambler.descramble(input, mapOf("x-enc-seed" to "5", "x-enc-len" to "4")))
            assertContentEquals(Keystream.Lcg.xor(input, 5, 4), result.value)
            assertEquals(0, codec.decodedBytes.size)
        }

    @Test
    fun `the input bytes are never changed`() =
        runTest {
            val input = codec.encode(tileIndexRaster(50, 50))
            val before = input.copyOf()
            descrambler.descramble(input, scrambleHeaders + mapOf("x-enc-seed" to "5", "x-enc-len" to "20"))
            assertContentEquals(before, input)
        }
}
