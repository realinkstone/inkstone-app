package moe.boundless.data.sources.descramble

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import moe.boundless.core.common.DispatcherProvider

/** The bytes whose unsigned values are [values], so a test can write 255 where a Kotlin byte would need -1. */
internal fun unsignedBytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

/** The unsigned value of every byte of [this]. */
internal fun ByteArray.unsignedValues(): List<Int> = map { it.toInt() and 0xFF }

/** Runs everything where it is called, so a descrambler test needs no scheduler and never waits for a thread. */
internal object DescrambleTestDispatchers : DispatcherProvider {
    override val io: CoroutineDispatcher = Dispatchers.Unconfined
    override val default: CoroutineDispatcher = Dispatchers.Unconfined
    override val main: CoroutineDispatcher = Dispatchers.Unconfined
}

/** A raster whose pixel at column x and row y is `0xFF000000 + y * 65536 + x`, so every position tells itself apart. */
internal fun labelledRaster(
    width: Int,
    height: Int,
): Raster = Raster(width, height, IntArray(width * height) { (0xFF shl 24) or ((it / width) shl 16) or (it % width) })

/**
 * A raster of [width] by [height] in which every pixel of tile `i` of the 5 by 5 grid is `i`, and the strip the grid does
 * not cover is `-1`. Reading a tile back is reading one pixel.
 */
internal fun tileIndexRaster(
    width: Int,
    height: Int,
): Raster {
    val tileWidth = width / GRID_COLUMNS
    val tileHeight = height / GRID_ROWS
    return Raster(
        width,
        height,
        IntArray(width * height) {
            val column = (it % width) / tileWidth
            val row = (it / width) / tileHeight
            if (column < GRID_COLUMNS && row < GRID_ROWS) row * GRID_COLUMNS + column else -1
        },
    )
}

/** The index in the middle of each of the 25 tiles of a [tileIndexRaster], in destination order. */
internal fun Raster.tileIndexes(): List<Int> {
    val tileWidth = width / GRID_COLUMNS
    val tileHeight = height / GRID_ROWS
    return (0 until TILE_COUNT).map { tile ->
        val x = (tile % GRID_COLUMNS) * tileWidth + tileWidth / 2
        val y = (tile / GRID_COLUMNS) * tileHeight + tileHeight / 2
        pixels[y * width + x]
    }
}

/**
 * [original] as the scrambler left it: the tile that belongs at `d` sits at `order[d]`, and the strip the grid does not
 * cover stays where it is. Undoing this is what the descrambler does.
 */
internal fun scrambled(
    original: Raster,
    order: IntArray,
): Raster {
    val tileWidth = original.width / GRID_COLUMNS
    val tileHeight = original.height / GRID_ROWS
    val pixels = original.pixels.copyOf()
    for (destination in 0 until TILE_COUNT) {
        val sourceX = (destination % GRID_COLUMNS) * tileWidth
        val sourceY = (destination / GRID_COLUMNS) * tileHeight
        val targetX = (order[destination] % GRID_COLUMNS) * tileWidth
        val targetY = (order[destination] / GRID_COLUMNS) * tileHeight
        for (row in 0 until tileHeight) {
            val start = (sourceY + row) * original.width + sourceX
            original.pixels.copyInto(pixels, (targetY + row) * original.width + targetX, start, start + tileWidth)
        }
    }
    return Raster(original.width, original.height, pixels)
}

/** The integers written in [parts], separated by blanks, so a long table of expected values stays compact. */
internal fun intsOf(vararg parts: String): IntArray =
    parts
        .joinToString(" ")
        .split(' ')
        .filter { it.isNotEmpty() }
        .map { it.toInt() }
        .toIntArray()
