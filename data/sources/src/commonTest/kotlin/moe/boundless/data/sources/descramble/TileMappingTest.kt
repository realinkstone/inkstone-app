package moe.boundless.data.sources.descramble

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/**
 * Which tile ends up where, for headers of every algorithm, with and without a hash. Each expected list is, for each of the
 * 25 destination tiles, the index of the scrambled tile that `descrambleImageBytes` of lib/sources/image_descrambler.dart
 * moved there when it was run on a 200 by 200 PNG of 25 flat colours. The pixels go through a fake codec, so what is
 * checked is the order, not the JPEG.
 */
class TileMappingTest {
    private class Case(
        val name: String,
        val headers: Map<String, String>,
        val mapping: List<Int>,
    )

    private val cases =
        listOf(
            Case(
                "seed 12345 no algo",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "12345"),
                listOf(2, 1, 0, 7, 4, 9, 5, 10, 6, 18, 22, 21, 3, 17, 12, 20, 14, 11, 24, 23, 13, 19, 16, 15, 8),
            ),
            Case(
                "seed 12345 algo 1",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "12345", "x-scramble-algo" to "1"),
                listOf(2, 1, 0, 7, 4, 9, 5, 10, 6, 18, 22, 21, 3, 17, 12, 20, 14, 11, 24, 23, 13, 19, 16, 15, 8),
            ),
            Case(
                "seed 777 algo 2 hash 03632",
                mapOf(
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "777",
                    "x-scramble-algo" to "2",
                    "x-scramble-hash" to "03632",
                ),
                listOf(8, 19, 14, 21, 0, 16, 5, 3, 4, 15, 22, 6, 18, 13, 12, 24, 20, 23, 2, 17, 1, 10, 9, 7, 11),
            ),
            Case(
                "seed 42 algo 3 hash 02900",
                mapOf(
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "42",
                    "x-scramble-algo" to "3",
                    "x-scramble-hash" to "02900",
                ),
                listOf(10, 22, 14, 24, 3, 16, 19, 4, 12, 5, 11, 1, 17, 6, 2, 0, 13, 18, 8, 21, 23, 7, 20, 9, 15),
            ),
            Case(
                "seed 58414 algo 3 hash 03632",
                mapOf(
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "58414",
                    "x-scramble-algo" to "3",
                    "x-scramble-hash" to "03632",
                ),
                listOf(18, 23, 11, 9, 19, 10, 17, 21, 4, 14, 3, 12, 6, 16, 22, 8, 13, 20, 7, 24, 1, 0, 2, 5, 15),
            ),
            Case(
                "seed 58414 algo 1 hash 03632",
                mapOf(
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "58414",
                    "x-scramble-algo" to "1",
                    "x-scramble-hash" to "03632",
                ),
                listOf(13, 0, 23, 1, 21, 3, 4, 12, 18, 22, 15, 7, 5, 8, 11, 9, 17, 10, 6, 20, 14, 16, 2, 24, 19),
            ),
            Case(
                "seed -5 algo 1",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "-5", "x-scramble-algo" to "1"),
                listOf(0, 22, 2, 13, 8, 20, 3, 5, 18, 11, 12, 21, 9, 23, 14, 4, 1, 15, 16, 10, 7, 6, 19, 24, 17),
            ),
            Case(
                "seed 4294967301 algo 3",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "4294967301", "x-scramble-algo" to "3"),
                listOf(8, 15, 4, 14, 18, 17, 11, 3, 10, 21, 20, 22, 2, 23, 6, 13, 7, 16, 0, 19, 24, 1, 12, 9, 5),
            ),
            Case(
                "seed 99 algo 1 hash padded",
                mapOf(
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "99",
                    "x-scramble-algo" to "1",
                    "x-scramble-hash" to " 02900 ",
                ),
                listOf(22, 17, 2, 24, 4, 6, 3, 9, 8, 19, 5, 7, 11, 20, 13, 16, 14, 23, 0, 10, 12, 1, 18, 15, 21),
            ),
            Case(
                "seed 99 algo 1 hash unknown",
                mapOf(
                    "x-scramble-grid" to "5x5",
                    "x-scramble-seed" to "99",
                    "x-scramble-algo" to "1",
                    "x-scramble-hash" to "12345",
                ),
                listOf(4, 20, 12, 17, 10, 23, 1, 13, 6, 22, 2, 14, 0, 3, 8, 7, 11, 19, 18, 9, 5, 21, 16, 24, 15),
            ),
            Case(
                "seed 0x10 algo 1",
                mapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "0x10", "x-scramble-algo" to "1"),
                listOf(12, 6, 23, 16, 22, 3, 19, 5, 4, 7, 15, 1, 20, 11, 13, 14, 10, 8, 2, 17, 18, 0, 21, 24, 9),
            ),
        )

    private val codec = FakeRasterCodec()
    private val descrambler = DefaultImageDescrambler(codec, DescrambleTestDispatchers)

    private suspend fun run(
        input: ByteArray,
        headers: Map<String, String>,
    ): Raster {
        val result = assertIs<Outcome.Success<ByteArray>>(descrambler.descramble(input, headers))
        return assertNotNull(codec.decode(result.value))
    }

    @Test
    fun `tiles land where the Dart function put them`() =
        runTest {
            val input = codec.encode(tileIndexRaster(200, 200))
            for (case in cases) {
                assertEquals(case.mapping, run(input, case.headers).tileIndexes(), case.name)
            }
        }

    @Test
    fun `layer one and layer two apply in that order`() =
        runTest {
            val encoded = Keystream.Lcg.xor(codec.encode(tileIndexRaster(200, 200)), 777, 100_000)
            val headers = mapOf("x-enc-seed" to "777", "x-enc-len" to "100000", "x-scramble-grid" to "5x5", "x-scramble-seed" to "12345")
            assertEquals(cases.first().mapping, run(encoded, headers).tileIndexes())
        }

    @Test
    fun `the result keeps the size of the picture`() =
        runTest {
            val raster = run(codec.encode(tileIndexRaster(200, 150)), cases.first().headers)
            assertEquals(200, raster.width)
            assertEquals(150, raster.height)
        }

    @Test
    fun `the result is encoded as JPEG at quality 90`() =
        runTest {
            run(codec.encode(tileIndexRaster(50, 50)), cases.first().headers)
            assertContentEquals(listOf(90), codec.qualities)
        }
}
