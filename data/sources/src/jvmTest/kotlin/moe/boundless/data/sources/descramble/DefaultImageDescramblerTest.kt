package moe.boundless.data.sources.descramble

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The whole descrambler over the JDK's real codec: a scrambled picture goes in and the original comes out as a JPEG. */
class DefaultImageDescramblerTest {
    private val codec = JvmRasterCodec()
    private val descrambler = DefaultImageDescrambler(codec, DescrambleTestDispatchers)

    private class Scheme(
        val label: String,
        val seed: Long,
        val algo: String?,
        val hash: String?,
    ) {
        val useXorshift = algo == "3"
        val hashValue =
            if (hash == "03632") {
                58414L
            } else if (hash == "02900") {
                117532L
            } else {
                0L
            }

        fun order(): IntArray = buildTileOrder(seed xor hashValue, TILE_COUNT, useXorshift)

        fun headers(): Map<String, String> =
            buildMap {
                put("x-scramble-grid", "5x5")
                put("x-scramble-seed", seed.toString())
                if (algo != null) put("x-scramble-algo", algo)
                if (hash != null) put("x-scramble-hash", hash)
            }
    }

    private val schemes =
        listOf(
            Scheme("lcg without algorithm", 12345, null, null),
            Scheme("lcg algorithm 1", 98765, "1", null),
            Scheme("algorithm 2 with the first hash", 777, "2", "03632"),
            Scheme("xorshift with the second hash", 42, "3", "02900"),
            Scheme("negative seed", -5, "1", null),
        )

    private suspend fun run(
        input: ByteArray,
        headers: Map<String, String>,
    ): Raster {
        val result = assertIs<Outcome.Success<ByteArray>>(descrambler.descramble(input, headers))
        assertEquals(listOf(0xFF, 0xD8), result.value.take(2).map { it.toInt() and 0xFF })
        assertEquals(listOf(0xFF, 0xD9), result.value.takeLast(2).map { it.toInt() and 0xFF })
        return assertNotNull(codec.decode(result.value))
    }

    @Test
    fun `a scrambled 100 by 100 gradient is restored within JPEG tolerance`() =
        runTest {
            val original = RasterImages.gradient(100, 100)
            for (scheme in schemes) {
                val scrambledRaster = scrambled(original, scheme.order())
                assertTrue(RasterImages.meanError(original, scrambledRaster) > 10, "${scheme.label} did not move tiles")
                val restored = run(JvmImages.png(scrambledRaster), scheme.headers())
                assertEquals(100, restored.width)
                assertEquals(100, restored.height)
                val mean = RasterImages.meanError(original, restored)
                val max = RasterImages.maxError(original, restored)
                assertTrue(mean < 2.5, "${scheme.label} mean $mean")
                assertTrue(max < 20, "${scheme.label} max $max")
            }
        }

    @Test
    fun `a scrambled JPEG is restored too`() =
        runTest {
            val original = RasterImages.gradient(100, 100)
            val scheme = schemes[0]
            val jpeg = assertNotNull(codec.encodeJpeg(scrambled(original, scheme.order()), 95))
            val restored = run(jpeg, scheme.headers())
            assertTrue(RasterImages.meanError(original, restored) < 4, "mean ${RasterImages.meanError(original, restored)}")
        }

    @Test
    fun `byte encoding is undone before the tiles are`() =
        runTest {
            val original = RasterImages.gradient(100, 100)
            val scheme = schemes[3]
            val png = JvmImages.png(scrambled(original, scheme.order()))
            val encoded = Keystream.Lcg.xor(png, 424242, 5000)
            val headers = scheme.headers() + mapOf("x-enc-seed" to "424242", "x-enc-len" to "5000")
            val restored = run(encoded, headers)
            assertTrue(RasterImages.meanError(original, restored) < 2.5)
        }

    @Test
    fun `algorithm 2 finds the real signature of a PNG among the candidates`() =
        runTest {
            val original = RasterImages.gradient(100, 100)
            val scheme = schemes[1]
            val png = JvmImages.png(scrambled(original, scheme.order()))
            // An even seed makes the raw and the odd xorshift differ, so this is the second candidate, not the first.
            val seed = 2463534242L
            for (keystream in Keystream.entries) {
                val encoded = keystream.xor(png, seed, 100_000)
                val headers = scheme.headers() + mapOf("x-enc-seed" to "$seed", "x-enc-len" to "100000", "x-enc-algo" to "2")
                val restored = run(encoded, headers)
                assertTrue(RasterImages.meanError(original, restored) < 2.5, "$keystream")
            }
        }

    @Test
    fun `a size that is not a multiple of 5 keeps its edge strips`() =
        runTest {
            val original = RasterImages.gradient(103, 107)
            val scheme = schemes[0]
            val restored = run(JvmImages.png(scrambled(original, scheme.order())), scheme.headers())
            assertEquals(103, restored.width)
            assertEquals(107, restored.height)
            assertTrue(RasterImages.meanError(original, restored) < 2.5)
            // The right and bottom strips are real picture, not the black Dart leaves there.
            val corner = restored.pixels[106 * 103 + 102]
            assertTrue(((corner shr 16) and 0xFF) > 200 && ((corner shr 8) and 0xFF) > 200, "corner ${corner.toUInt().toString(16)}")
        }

    @Test
    fun `a grey page stays grey and keeps its level`() =
        runTest {
            val original = RasterImages.greyGradient(100, 100)
            val scheme = schemes[2]
            val restored = run(JvmImages.greyPng(scrambled(original, scheme.order())), scheme.headers())
            assertTrue(RasterImages.meanError(original, restored) < 2.5, "mean ${RasterImages.meanError(original, restored)}")
            assertTrue(RasterImages.maxError(original, restored) < 12, "max ${RasterImages.maxError(original, restored)}")
        }

    @Test
    fun `a picture of exactly 5 by 5 pixels is shuffled by single pixels`() =
        runTest {
            val original = RasterImages.gradient(5, 5)
            val scheme = schemes[0]
            val restored = run(JvmImages.png(scrambled(original, scheme.order())), scheme.headers())
            assertEquals(5, restored.width)
            assertEquals(5, restored.height)
        }

    @Test
    fun `without headers the same array comes back`() =
        runTest {
            val png = JvmImages.png(RasterImages.gradient(10, 10))
            val result = assertIs<Outcome.Success<ByteArray>>(descrambler.descramble(png, emptyMap()))
            assertSame(png, result.value)
        }

    @Test
    fun `byte encoding alone returns the decoded file without encoding it again`() =
        runTest {
            val png = JvmImages.png(RasterImages.gradient(10, 10))
            val encoded = Keystream.Lcg.xor(png, 99, 64)
            val result =
                assertIs<Outcome.Success<ByteArray>>(
                    descrambler.descramble(
                        encoded,
                        mapOf(
                            "x-enc-seed" to "99",
                            "x-enc-len" to "64",
                        ),
                    ),
                )
            assertContentEquals(png, result.value)
        }

    @Test
    fun `a picture under 5 pixels fails with the Dart message`() =
        runTest {
            val scheme = schemes[0]
            val failure = assertIs<Outcome.Failure>(descrambler.descramble(JvmImages.png(RasterImages.gradient(4, 100)), scheme.headers()))
            assertEquals("Image too small to reassemble a 5x5 tile grid", failure.error.message)
        }

    @Test
    fun `bytes that are not an image fail with the Dart message`() =
        runTest {
            val failure = assertIs<Outcome.Failure>(descrambler.descramble("not a picture".encodeToByteArray(), schemes[0].headers()))
            assertEquals("Failed to decode image for tile descrambling", failure.error.message)
        }
}
