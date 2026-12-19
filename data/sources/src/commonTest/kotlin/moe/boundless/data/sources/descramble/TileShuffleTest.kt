package moe.boundless.data.sources.descramble

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame

/** The tile logic on its own, over a raster in which every pixel tells its position. */
class TileShuffleTest {
    private fun descramble(
        source: Raster,
        seed: Long,
        useXorshift: Boolean,
    ): Raster = assertIs<Outcome.Success<Raster>>(descrambleTiles(source, seed, useXorshift)).value

    @Test
    fun `undoing a scramble gives the original back for either generator`() {
        val original = labelledRaster(100, 100)
        for (seed in listOf(1L, 12345L, -5L, 4294967301L, 777L xor 58414L)) {
            for (useXorshift in listOf(false, true)) {
                val scrambledRaster = scrambled(original, buildTileOrder(seed, TILE_COUNT, useXorshift))
                assertEquals(false, original.pixels.contentEquals(scrambledRaster.pixels), "seed $seed was a no-op")
                val restored = descramble(scrambledRaster, seed, useXorshift)
                assertContentEquals(original.pixels, restored.pixels, "seed $seed xorshift $useXorshift")
            }
        }
    }

    @Test
    fun `a size that is not a multiple of 5 keeps its right and bottom strips`() {
        val original = labelledRaster(103, 107)
        val order = buildTileOrder(12345, TILE_COUNT, false)
        val scrambledRaster = scrambled(original, order)
        val restored = descramble(scrambledRaster, 12345, false)
        assertContentEquals(original.pixels, restored.pixels)
        // The strip is what the scrambler left, so it is the scrambled picture's own pixels, not black.
        val strip = restored.pixels[(107 - 1) * 103 + (103 - 1)]
        assertEquals(original.pixels[(107 - 1) * 103 + (103 - 1)], strip)
        assertEquals(false, strip == 0)
    }

    @Test
    fun `tiles of one pixel are moved too`() {
        val original = labelledRaster(5, 5)
        val scrambledRaster = scrambled(original, buildTileOrder(99, TILE_COUNT, false))
        assertContentEquals(original.pixels, descramble(scrambledRaster, 99, false).pixels)
    }

    @Test
    fun `a picture narrower than 5 pixels is too small`() {
        for ((width, height) in listOf(4 to 100, 100 to 4, 4 to 4, 1 to 1, 0 to 0)) {
            val failure = assertIs<Outcome.Failure>(descrambleTiles(Raster(width, height, IntArray(width * height)), 5, false))
            assertEquals(AppError.Parse("Image too small to reassemble a 5x5 tile grid"), failure.error, "${width}x$height")
        }
    }

    @Test
    fun `the source raster is not changed`() {
        val original = labelledRaster(50, 50)
        val before = original.pixels.copyOf()
        val restored = descramble(original, 12345, false)
        assertContentEquals(before, original.pixels)
        assertNotSame(original.pixels, restored.pixels)
        assertEquals(50, restored.width)
        assertEquals(50, restored.height)
    }

    @Test
    fun `each destination tile comes from the position the order names`() {
        val source = tileIndexRaster(100, 100)
        val order = buildTileOrder(12345, TILE_COUNT, false)
        assertEquals(order.toList(), descramble(source, 12345, false).tileIndexes())
    }

    @Test
    fun `a tall strip is shuffled by its own tile height`() {
        val original = labelledRaster(40, 1000)
        val scrambledRaster = scrambled(original, buildTileOrder(31337, TILE_COUNT, true))
        assertContentEquals(original.pixels, descramble(scrambledRaster, 31337, true).pixels)
    }

    @Test
    fun `a round trip through the descrambler and a fake codec gives the original back`() =
        runTest {
            val codec = FakeRasterCodec()
            val descrambler = DefaultImageDescrambler(codec, DescrambleTestDispatchers)
            val original = labelledRaster(100, 100)
            for (seed in listOf(1L, 12345L, -5L)) {
                for (algo in listOf(null, "1", "2", "3")) {
                    val order = buildTileOrder(seed, TILE_COUNT, algo == "3")
                    val input = codec.encode(scrambled(original, order))
                    val headers = mutableMapOf("x-scramble-grid" to "5x5", "x-scramble-seed" to "$seed")
                    if (algo != null) headers["x-scramble-algo"] = algo
                    val result = assertIs<Outcome.Success<ByteArray>>(descrambler.descramble(input, headers))
                    val restored = assertNotNull(codec.decode(result.value))
                    assertContentEquals(original.pixels, restored.pixels, "seed $seed algo $algo")
                }
            }
        }
}
