package moe.boundless.core.model.reader

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How the platform gets one page picture into memory (ADR 0016). */
public sealed interface PageDecodePlan {
    /** One decode of [width] by [height] pixels, drawn whole. [sampleSize] is the power of two a codec subsamples by (1 for none). */
    public data class Whole(
        val width: Int,
        val height: Int,
        val sampleSize: Int,
    ) : PageDecodePlan

    /**
     * Too large to hold decoded or to draw as one texture: the picture scaled to [width] by [height] is decoded and drawn in
     * squares of [tileSide] pixels, only those in view.
     */
    public data class Tiles(
        val width: Int,
        val height: Int,
        val tileSide: Int,
    ) : PageDecodePlan
}

/**
 * Decides, from the picture's own size, whether a page is decoded whole or in tiles. The Flutter app tiled for its GPU texture
 * limit (8192, 16384 on some devices); the native renderers tile for the same limit and for the byte budget of
 * [ReaderBudgets.maxDirectPageBytes], so one tall strip page can never cost more than that decoded. The size comes from the
 * picture's header (BitmapFactory bounds, ImageIO properties), so no pixels have been read yet.
 */
public object PageDecoding {
    /** The side of a tile in pixels. */
    public const val TILE_SIDE: Int = 512

    private const val BYTES_PER_PIXEL = 4L

    /**
     * The plan for a picture of [sourceWidth] by [sourceHeight] shown [targetWidth] pixels wide. A picture is never enlarged: a
     * narrow page decodes at its own size.
     */
    public fun plan(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        budgets: ReaderBudgets,
        maxTextureSide: Int,
    ): PageDecodePlan {
        val srcW = max(1, sourceWidth)
        val srcH = max(1, sourceHeight)
        val scale = min(1.0, max(1, targetWidth).toDouble() / srcW)
        val outW = max(1, (srcW * scale).roundToInt())
        val outH = max(1, (srcH * scale).roundToInt())
        val bytes = outW.toLong() * outH.toLong() * BYTES_PER_PIXEL
        return if (bytes <= budgets.maxDirectPageBytes && max(outW, outH) <= maxTextureSide) {
            PageDecodePlan.Whole(outW, outH, sampleSize(srcW, outW))
        } else {
            PageDecodePlan.Tiles(outW, outH, TILE_SIDE)
        }
    }

    /** The largest power of two that leaves the picture at least [targetWidth] wide, the way a JPEG codec subsamples. */
    public fun sampleSize(
        sourceWidth: Int,
        targetWidth: Int,
    ): Int {
        var sample = 1
        val target = max(1, targetWidth)
        while (sourceWidth / (sample * 2) >= target) sample *= 2
        return sample
    }

    /** The long side of the small copy an ordinary tall page shows under its tiles while they come. */
    public const val PLACEHOLDER_SIDE: Int = 2048

    /** The width the small copy of a very tall page aims for: a 2048 long side made a webtoon slice under 100 pixels wide, and 300 showed as a blur while its tiles came back. */
    public const val PLACEHOLDER_WIDTH: Int = 420

    /** The longest side a small copy may have, whatever the page's shape. */
    public const val PLACEHOLDER_MAX_SIDE: Int = 8192

    /**
     * The long side of the small copy of a picture [width] by [height]: [PLACEHOLDER_SIDE], raised so a very tall page's copy is about
     * [PLACEHOLDER_WIDTH] pixels wide, held to [PLACEHOLDER_MAX_SIDE] and to the picture's own long side. Apple's `TiledImageSource`
     * keeps the same rule.
     */
    public fun placeholderLongestSide(
        width: Int,
        height: Int,
    ): Int {
        if (width <= 0 || height <= 0) return PLACEHOLDER_SIDE
        val longest = max(width, height)
        val forWidth = (PLACEHOLDER_WIDTH.toDouble() * longest / min(width, height)).roundToInt()
        return min(longest, min(PLACEHOLDER_MAX_SIDE, max(PLACEHOLDER_SIDE, forWidth)))
    }

    /**
     * The size a reader that draws a page as one picture decodes it at: [targetWidth] wide (never enlarged), then made smaller still
     * when that would cost more than [maxBytes] or have a side over [maxSide], keeping its shape. A very tall strip page loses
     * sharpness instead of taking the app's memory.
     */
    public fun wholeSize(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        maxBytes: Long,
        maxSide: Int,
    ): Pair<Int, Int> {
        val srcW = max(1, sourceWidth)
        val srcH = max(1, sourceHeight)
        var scale = min(1.0, max(1, targetWidth).toDouble() / srcW)
        val pixels = srcW.toDouble() * srcH * scale * scale
        val allowed = maxBytes.toDouble() / BYTES_PER_PIXEL
        if (pixels > allowed) scale *= sqrt(allowed / pixels)
        val side = max(srcW, srcH) * scale
        if (side > maxSide) scale *= maxSide / side
        return max(1, (srcW * scale).toInt()) to max(1, (srcH * scale).toInt())
    }
}
