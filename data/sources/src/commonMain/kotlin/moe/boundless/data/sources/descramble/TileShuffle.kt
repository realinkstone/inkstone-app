package moe.boundless.data.sources.descramble

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

internal const val GRID_COLUMNS = 5
internal const val GRID_ROWS = 5
internal const val TILE_COUNT = GRID_COLUMNS * GRID_ROWS

internal const val TILE_TOO_SMALL = "Image too small to reassemble a 5x5 tile grid"

/**
 * The shuffle the scrambler used, as the position each tile came from: entry `d` is where the tile that belongs at `d`
 * sits in the scrambled picture. It runs a Fisher-Yates shuffle from the last index down with the xorshift generator
 * (seeded with the low bit set) or the linear congruential one, and returns the inverse of the shuffled array.
 */
internal fun buildTileOrder(
    seed: Long,
    count: Int,
    useXorshift: Boolean,
): IntArray {
    val shuffled = IntArray(count) { it }
    var state = (if (useXorshift) seed or 1L else seed).toInt()
    for (last in count - 1 downTo 1) {
        state = if (useXorshift) nextXorshift(state) else nextShuffleLcg(state)
        val other = (state.toUInt() % (last + 1).toUInt()).toInt()
        val kept = shuffled[last]
        shuffled[last] = shuffled[other]
        shuffled[other] = kept
    }
    val inverse = IntArray(count)
    for (index in 0 until count) inverse[shuffled[index]] = index
    return inverse
}

/**
 * Puts each of the 25 tiles of [source] back where it belongs. A tile is `width / 5` by `height / 5` pixels, rounded
 * down, so a strip is left over at the right and bottom when the size is not a multiple of 5. The scrambler never moves
 * that strip, so the result starts as a copy of [source] and keeps it, where the Flutter app left it black. [source] is
 * not changed. A picture narrower or shorter than 5 pixels fails.
 */
internal fun descrambleTiles(
    source: Raster,
    seed: Long,
    useXorshift: Boolean,
): Outcome<Raster> {
    val tileWidth = source.width / GRID_COLUMNS
    val tileHeight = source.height / GRID_ROWS
    if (tileWidth <= 0 || tileHeight <= 0) return Outcome.Failure(AppError.Parse(TILE_TOO_SMALL))
    val order = buildTileOrder(seed, TILE_COUNT, useXorshift)
    val pixels = source.pixels.copyOf()
    for (destination in 0 until TILE_COUNT) {
        val from = order[destination]
        val fromX = (from % GRID_COLUMNS) * tileWidth
        val fromY = (from / GRID_COLUMNS) * tileHeight
        val toX = (destination % GRID_COLUMNS) * tileWidth
        val toY = (destination / GRID_COLUMNS) * tileHeight
        for (row in 0 until tileHeight) {
            val start = (fromY + row) * source.width + fromX
            source.pixels.copyInto(pixels, (toY + row) * source.width + toX, start, start + tileWidth)
        }
    }
    return Outcome.Success(Raster(source.width, source.height, pixels))
}
