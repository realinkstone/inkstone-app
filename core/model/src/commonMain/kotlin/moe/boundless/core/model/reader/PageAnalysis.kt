package moe.boundless.core.model.reader

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A small decoded picture the platform hands to the page analysis. Image bytes never pass through Kotlin (ADR 0008): the
 * platform decodes and downsamples to a thumbnail itself and answers these reads over its own buffer, so the scans below cost a
 * few thousand single pixel reads and no copy.
 */
public interface PixelGrid {
    /** Width in pixels. */
    public val width: Int

    /** Height in pixels. */
    public val height: Int

    /** The pixel at ([x], [y]) as 0xRRGGBB (alpha ignored). */
    public fun rgb(
        x: Int,
        y: Int,
    ): Int
}

/** A [PixelGrid] over an array of RGB values, row by row. For tests and for a platform that already holds the pixels. */
public class ArrayPixelGrid(
    override val width: Int,
    override val height: Int,
    private val pixels: IntArray,
) : PixelGrid {
    override fun rgb(
        x: Int,
        y: Int,
    ): Int = pixels[y * width + x] and 0xFFFFFF
}

/** Fraction (0 to 1) of the page trimmed off each edge, as a real border scan produces them: a scanned border is rarely symmetric. */
public data class CropInsets(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
)

/** A uniform scale plus the two anchor fractions (-1 to 1 style) that recentre an asymmetric crop's surviving content. */
public data class CropTransform(
    val scale: Double,
    val alignX: Double,
    val alignY: Double,
)

/** The crop maths and the border scan (ported from `border_crop_scanner.dart`). */
public object BorderCrop {
    /** A scan never crops away more than this fraction of either axis, so a near solid page keeps most of itself. */
    public const val MAX_INSET_FRACTION: Double = 0.2

    /** How far a sampled channel can drift from the corner colour and still count as the same border. */
    public const val COLOUR_TOLERANCE: Int = 12

    /** The samples taken along an edge row. */
    public const val SAMPLE_COUNT: Int = 24

    /** The longest side the platform needs to decode for a scan. Insets come out as fractions, so a thumbnail is enough. */
    public const val SCAN_LONG_SIDE: Int = 256

    /** At most this many chapters keep scan results, oldest touched first dropped. */
    public const val MAX_CACHED_CHAPTERS: Int = 3

    /**
     * The crop and rescale for four independent insets: scale about the page so the surviving content fills the cell, and the
     * anchor that keeps its midpoint centred. Equal insets `p` reduce to the symmetric `1 / (1 - 2p)` about the centre.
     */
    public fun transformFor(insets: CropInsets): CropTransform {
        val horizontal = 1 / (1 - insets.left - insets.right)
        val vertical = 1 / (1 - insets.top - insets.bottom)
        val scale = max(horizontal, vertical)
        if (scale <= 1) return CropTransform(1.0, 0.0, 0.0)
        return CropTransform(
            scale = scale,
            alignX = scale * (insets.left - insets.right) / (scale - 1),
            alignY = scale * (insets.top - insets.bottom) / (scale - 1),
        )
    }

    /** The fixed percent crop: [percent] (0 to 25) off every edge, rescaled about the centre. 1 when there is nothing to crop. */
    public fun fixedPercentScale(percent: Double): Double {
        val p = percent.coerceIn(0.0, 25.0) / 100
        return if (p <= 0) 1.0 else 1 / (1 - 2 * p)
    }

    /** Scans all four edges of [grid]. Null for an empty grid. A page with no border returns all zero insets. */
    public fun scan(grid: PixelGrid): CropInsets? {
        val w = grid.width
        val h = grid.height
        if (w <= 0 || h <= 0) return null
        val maxHorizontal = (w * MAX_INSET_FRACTION).toInt()
        val maxVertical = (h * MAX_INSET_FRACTION).toInt()
        return CropInsets(
            left = scanEdge(grid, Edge.Left, maxHorizontal).toDouble() / w,
            top = scanEdge(grid, Edge.Top, maxVertical).toDouble() / h,
            right = scanEdge(grid, Edge.Right, maxHorizontal).toDouble() / w,
            bottom = scanEdge(grid, Edge.Bottom, maxVertical).toDouble() / h,
        )
    }

    private enum class Edge { Left, Top, Right, Bottom }

    private fun pixelAt(
        grid: PixelGrid,
        edge: Edge,
        depth: Int,
        along: Int,
    ): Int =
        when (edge) {
            Edge.Left -> grid.rgb(depth, along)
            Edge.Right -> grid.rgb(grid.width - 1 - depth, along)
            Edge.Top -> grid.rgb(along, depth)
            Edge.Bottom -> grid.rgb(along, grid.height - 1 - depth)
        }

    /**
     * How far a near uniform run of the corner colour extends inward from [edge], capped at [maxInset]. Each step inward
     * samples a spread of pixels along the perpendicular axis and keeps going while every sample matches the corner colour
     * within the tolerance.
     */
    private fun scanEdge(
        grid: PixelGrid,
        edge: Edge,
        maxInset: Int,
    ): Int {
        if (maxInset <= 0) return 0
        val length = if (edge == Edge.Left || edge == Edge.Right) grid.height else grid.width
        if (length <= 0) return 0
        val step = if (length < SAMPLE_COUNT) 1 else length / SAMPLE_COUNT
        val corner = pixelAt(grid, edge, 0, 0)
        var inset = 0
        for (depth in 0 until maxInset) {
            var rowIsBorder = true
            var along = 0
            while (along < length) {
                if (!matches(pixelAt(grid, edge, depth, along), corner)) {
                    rowIsBorder = false
                    break
                }
                along += step
            }
            if (!rowIsBorder) break
            inset = depth + 1
        }
        return inset
    }

    private fun matches(
        pixel: Int,
        border: Int,
    ): Boolean =
        abs(((pixel shr 16) and 0xFF) - ((border shr 16) and 0xFF)) <= COLOUR_TOLERANCE &&
            abs(((pixel shr 8) and 0xFF) - ((border shr 8) and 0xFF)) <= COLOUR_TOLERANCE &&
            abs((pixel and 0xFF) - (border and 0xFF)) <= COLOUR_TOLERANCE
}

/**
 * The colour an Automatic reader background takes from a page (ported from `page_background_sampler.dart`): the average of the
 * outermost ring of a 48 by 48 thumbnail when that ring is near uniform, else pure white or black by which the ring is closer
 * to. Plain pixel statistics, no model.
 */
public object PageBackgroundSample {
    /** The thumbnail side the platform decodes for a sample. */
    public const val GRID: Int = 48

    /** Smaller pictures are not sampled. */
    public const val MIN_SIDE: Int = 4

    /** Bytes past this are left unsampled rather than decoded in full. */
    public const val MAX_BYTES: Long = 24L * 1024 * 1024

    /** How many page colours the platform remembers, least recently used dropped. */
    public const val MAX_CACHED: Int = 160

    private const val TOLERANCE = 22
    private const val UNIFORM_SHARE = 0.9
    private const val LIGHT = 0.5

    /** The ARGB colour for a thumbnail [grid], or null when it is smaller than [MIN_SIDE]. */
    public fun of(grid: PixelGrid): Int? {
        if (grid.width < MIN_SIDE || grid.height < MIN_SIDE) return null
        val w = grid.width
        val h = grid.height
        val ring = ArrayList<Int>(2 * (w + h))
        for (i in 0 until w) {
            ring.add(grid.rgb(i, 0))
            ring.add(grid.rgb(i, h - 1))
        }
        for (i in 1 until h - 1) {
            ring.add(grid.rgb(0, i))
            ring.add(grid.rgb(w - 1, i))
        }
        var r = 0.0
        var g = 0.0
        var b = 0.0
        for (p in ring) {
            r += (p shr 16) and 0xFF
            g += (p shr 8) and 0xFF
            b += p and 0xFF
        }
        val mr = r / ring.size
        val mg = g / ring.size
        val mb = b / ring.size
        val inside =
            ring.count { p ->
                abs(((p shr 16) and 0xFF) - mr) <= TOLERANCE && abs(((p shr 8) and 0xFF) - mg) <= TOLERANCE &&
                    abs((p and 0xFF) - mb) <= TOLERANCE
            }
        if (inside.toDouble() / ring.size < UNIFORM_SHARE) {
            val luminance = (0.2126 * mr + 0.7152 * mg + 0.0722 * mb) / 255
            return if (luminance > LIGHT) WHITE else BLACK
        }
        return (0xFF shl 24) or (snap(mr) shl 16) or (snap(mg) shl 8) or snap(mb)
    }

    private fun snap(value: Double): Int {
        val c = value.roundToInt().coerceIn(0, 255)
        return when {
            c >= 250 -> 255
            c <= 5 -> 0
            else -> c
        }
    }

    private val WHITE = 0xFFFFFFFF.toInt()
    private val BLACK = 0xFF000000.toInt()
}
