package moe.boundless.data.sources.descramble

import kotlin.io.encoding.Base64
import kotlin.math.abs

/** Pictures and comparisons the codec tests of every platform share. */
internal object RasterImages {
    /** A 4 by 2 PNG: the left two columns are pure red and the right two pure blue. */
    val redAndBluePng: ByteArray =
        Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAQAAAACCAIAAADwyuo0AAAAE0lEQVR4nGP4z8AARGDiPwMyBwBnsgf5Q2OaZwAAAABJRU5ErkJggg==")

    /** A 4 by 2 8 bit grey PNG in which every pixel has level 100. */
    val greyPng: ByteArray =
        Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAAQAAAACCAAAAABawyK/AAAADklEQVR4nGNIAQIGEAEAD6oDIaufXP8AAAAASUVORK5CYII=")

    /** A smooth picture: red grows to the right, green grows downwards, blue is flat. */
    fun gradient(
        width: Int,
        height: Int,
    ): Raster =
        Raster(
            width,
            height,
            IntArray(width * height) {
                val x = it % width
                val y = it / width
                (0xFF shl 24) or ((x * 255 / (width - 1)) shl 16) or ((y * 255 / (height - 1)) shl 8) or 128
            },
        )

    /** A grey version of [gradient]: the level grows to the right and downwards together. */
    fun greyGradient(
        width: Int,
        height: Int,
    ): Raster =
        Raster(
            width,
            height,
            IntArray(width * height) {
                val level = ((it % width) * 120 / (width - 1)) + ((it / width) * 120 / (height - 1)) + 10
                (0xFF shl 24) or (level shl 16) or (level shl 8) or level
            },
        )

    /** The average difference over the red, green and blue channels of two rasters of one size. */
    fun meanError(
        first: Raster,
        second: Raster,
    ): Double {
        check(first.width == second.width && first.height == second.height) { "sizes differ" }
        var sum = 0L
        for (index in first.pixels.indices) sum += distances(first.pixels[index], second.pixels[index]).sum()
        return sum.toDouble() / (first.pixels.size * CHANNELS)
    }

    /** The largest difference in any channel of any pixel of two rasters of one size. */
    fun maxError(
        first: Raster,
        second: Raster,
    ): Int {
        check(first.width == second.width && first.height == second.height) { "sizes differ" }
        var largest = 0
        for (index in first.pixels.indices) {
            val distance = distances(first.pixels[index], second.pixels[index]).max()
            if (distance > largest) largest = distance
        }
        return largest
    }

    /** The red, green and blue levels of [pixel]. */
    fun channels(pixel: Int): List<Int> = listOf((pixel shr 16) and 0xFF, (pixel shr 8) and 0xFF, pixel and 0xFF)

    private fun distances(
        first: Int,
        second: Int,
    ): List<Int> = channels(first).zip(channels(second)) { a, b -> abs(a - b) }

    private const val CHANNELS = 3
}
