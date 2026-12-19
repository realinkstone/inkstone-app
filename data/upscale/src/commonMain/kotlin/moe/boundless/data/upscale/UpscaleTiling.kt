package moe.boundless.data.upscale

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The tiling of the model (the Flutter `UpscaleEngine`): the graph takes a fixed 256 by 256 float picture and answers 512 by 512, because
 * a fixed shape is what lets a GPU take the whole graph. An image is cut into 256 px tiles whose outer [PAD] px on every side are context
 * only: that ring is dropped from the answer and the inner [CORE] px of each tile is copied out. With 20 px of context or more the tiled
 * result equals running the whole image at once, so no seam needs blending. Pixels past the image border repeat the edge instead of being
 * zero, so a border tile does not pick up a dark rim.
 */
public object UpscaleTiling {
    public const val TILE: Int = 256
    public const val SCALE: Int = 2
    public const val PAD: Int = 24
    public const val CORE: Int = TILE - 2 * PAD

    /** The floats of one model input: [TILE] squared pixels of three channels. */
    public const val INPUT_FLOATS: Int = TILE * TILE * 3

    /** The floats of one model answer. */
    public const val OUTPUT_FLOATS: Int = TILE * SCALE * TILE * SCALE * 3

    /** How many model runs an image of this size takes, for progress and for cost estimates. */
    public fun tileCount(
        width: Int,
        height: Int,
    ): Int = ((width + CORE - 1) / CORE) * ((height + CORE - 1) / CORE)

    private val unit: FloatArray = FloatArray(256) { it / 255f }

    /** Fills [input] with the tile whose core starts at ([x0], [y0]) of the straight RGBA picture [rgba], context included. */
    public fun fillInput(
        rgba: ByteArray,
        width: Int,
        height: Int,
        x0: Int,
        y0: Int,
        input: FloatArray,
        columns: IntArray = IntArray(TILE),
    ) {
        for (xx in 0 until TILE) columns[xx] = clamp(x0 - PAD + xx, width - 1) * 4
        var o = 0
        for (yy in 0 until TILE) {
            val rowBase = clamp(y0 - PAD + yy, height - 1) * width * 4
            for (xx in 0 until TILE) {
                val p = rowBase + columns[xx]
                input[o] = unit[rgba[p].toInt() and 0xFF]
                input[o + 1] = unit[rgba[p + 1].toInt() and 0xFF]
                input[o + 2] = unit[rgba[p + 2].toInt() and 0xFF]
                o += 3
            }
        }
    }

    /**
     * Copies the core of the model's [output] for the tile at ([x0], [y0]) into the straight RGBA picture [out], which is [SCALE] times the
     * size of the source. [grayscale] rebuilds the pixel from its luminance, because the model adds faint false color to gray art.
     */
    public fun copyOutput(
        output: FloatArray,
        width: Int,
        height: Int,
        x0: Int,
        y0: Int,
        out: ByteArray,
        grayscale: Boolean,
    ) {
        val outWidth = width * SCALE
        val outTile = TILE * SCALE
        val skip = PAD * SCALE
        val coreW = min(CORE, width - x0) * SCALE
        val coreH = min(CORE, height - y0) * SCALE
        for (oy in 0 until coreH) {
            var si = ((skip + oy) * outTile + skip) * 3
            var di = ((y0 * SCALE + oy) * outWidth + x0 * SCALE) * 4
            for (ox in 0 until coreW) {
                val r = toByte(output[si])
                val g = toByte(output[si + 1])
                val b = toByte(output[si + 2])
                if (grayscale) {
                    val l = (r * 299 + g * 587 + b * 114 + 500) / 1000
                    out[di] = l.toByte()
                    out[di + 1] = l.toByte()
                    out[di + 2] = l.toByte()
                } else {
                    out[di] = r.toByte()
                    out[di + 1] = g.toByte()
                    out[di + 2] = b.toByte()
                }
                out[di + 3] = 255.toByte()
                si += 3
                di += 4
            }
        }
    }

    /**
     * True when no sampled pixel has meaningful chroma: a black and white page or cover. A sparse grid of about 20 thousand pixels is
     * looked at, and a page counts as gray when fewer than half a percent of them are colored.
     */
    public fun looksGrayscale(
        rgba: ByteArray,
        width: Int,
        height: Int,
    ): Boolean {
        val step = max(1, sqrt(width.toDouble() * height / SAMPLES).toInt())
        var colored = 0
        var total = 0
        var y = 0
        while (y < height) {
            var x = 0
            while (x < width) {
                val p = (y * width + x) * 4
                val r = rgba[p].toInt() and 0xFF
                val g = rgba[p + 1].toInt() and 0xFF
                val b = rgba[p + 2].toInt() and 0xFF
                if (max(r, max(g, b)) - min(r, min(g, b)) > CHROMA) colored++
                total++
                x += step
            }
            y += step
        }
        return total > 0 && colored.toDouble() / total < COLORED_SHARE
    }

    private fun clamp(
        value: Int,
        max: Int,
    ): Int =
        if (value < 0) {
            0
        } else if (value > max) {
            max
        } else {
            value
        }

    private fun toByte(value: Float): Int {
        val x = (value * 255f + 0.5f).toInt()
        return if (x < 0) {
            0
        } else if (x > 255) {
            255
        } else {
            x
        }
    }

    private const val SAMPLES = 20_000
    private const val CHROMA = 12
    private const val COLORED_SHARE = 0.005
}
