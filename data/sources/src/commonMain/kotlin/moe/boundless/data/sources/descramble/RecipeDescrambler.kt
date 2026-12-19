package moe.boundless.data.sources.descramble

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

internal const val RECIPE_UNREADABLE = "The page's descramble recipe could not be read."
internal const val RECIPE_CROP_TOO_BIG = "The page is smaller than the size its recipe crops it to."

/** Runs a [DescrambleRecipe]: the XOR over the bytes first, then, when it has tiles, the shuffle on the decoded picture. */
internal object RecipeDescrambler {
    /** [bytes] as downloaded, put back in order by [recipe]; the result is the XOR'd bytes themselves when there are no tiles. */
    fun apply(
        bytes: ByteArray,
        recipe: DescrambleRecipe,
        codec: RasterCodec,
    ): Outcome<ByteArray> {
        val key = recipe.xorKey
        val plain =
            if (key == null) {
                bytes
            } else {
                ByteArray(bytes.size) { (bytes[it].toInt() xor key[it % key.size].toInt()).toByte() }
            }
        val order = recipe.order ?: return Outcome.Success(plain)
        val decoded = codec.decode(plain) ?: return Outcome.Failure(AppError.Parse(DECODE_FAILED))
        val cut =
            if (recipe.cropWidth != null && recipe.cropHeight != null) {
                crop(decoded, recipe.cropWidth, recipe.cropHeight) ?: return Outcome.Failure(AppError.Parse(RECIPE_CROP_TOO_BIG))
            } else {
                decoded
            }
        val tiled =
            permuteTiles(cut, recipe.cols, recipe.rows, order, recipe.flips, recipe.cropToTiles)
                ?: return Outcome.Failure(AppError.Parse(TILE_TOO_SMALL))
        return codec.encodeJpeg(tiled, JPEG_QUALITY)?.let { Outcome.Success(it) } ?: Outcome.Failure(AppError.Parse(ENCODE_FAILED))
    }

    /** The top left [width] by [height] of [source], or null when the picture is smaller. */
    fun crop(
        source: Raster,
        width: Int,
        height: Int,
    ): Raster? {
        if (width > source.width || height > source.height) return null
        if (width == source.width && height == source.height) return source
        val pixels = IntArray(width * height)
        for (row in 0 until height) source.pixels.copyInto(pixels, row * width, row * source.width, row * source.width + width)
        return Raster(width, height, pixels)
    }

    /**
     * Tile `d` of the result is tile `order[d]` of [source], mirrored as `flips[d]` says when there are flips (1 left to right, 2 top to
     * bottom, 3 both). The strips the tiles do not cover keep their pixels, or with [cropToTiles] are dropped and the result is the grid
     * of whole tiles. Null for a picture under one pixel a tile.
     */
    fun permuteTiles(
        source: Raster,
        cols: Int,
        rows: Int,
        order: IntArray,
        flips: IntArray? = null,
        cropToTiles: Boolean = false,
    ): Raster? {
        val tileWidth = source.width / cols
        val tileHeight = source.height / rows
        if (tileWidth <= 0 || tileHeight <= 0) return null
        val width = if (cropToTiles) tileWidth * cols else source.width
        val height = if (cropToTiles) tileHeight * rows else source.height
        val pixels =
            if (cropToTiles) {
                IntArray(width * height)
            } else {
                source.pixels.copyOf()
            }
        for (destination in order.indices) {
            val from = order[destination]
            val fromX = (from % cols) * tileWidth
            val fromY = (from / cols) * tileHeight
            val toX = (destination % cols) * tileWidth
            val toY = (destination / cols) * tileHeight
            val flip = flips?.get(destination) ?: 0
            val mirrorX = flip and 1 != 0
            val mirrorY = flip and 2 != 0
            for (row in 0 until tileHeight) {
                val sourceRow = if (mirrorY) tileHeight - 1 - row else row
                val start = (fromY + sourceRow) * source.width + fromX
                val target = (toY + row) * width + toX
                if (!mirrorX) {
                    source.pixels.copyInto(pixels, target, start, start + tileWidth)
                } else {
                    for (column in 0 until tileWidth) pixels[target + column] = source.pixels[start + tileWidth - 1 - column]
                }
            }
        }
        return Raster(width, height, pixels)
    }
}
