package moe.boundless.kmp.reader.comic

import moe.boundless.core.model.reader.PageDecoding
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One tile of a page too large to decode whole: a square of the picture in its own pixels, decoded at [level] (the `inSampleSize`, a
 * power of two) into a bitmap of at most 512 pixels on a side.
 */
internal data class TileSpec(
    val level: Int,
    val col: Int,
    val row: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    /** The cache key inside one page. */
    val key: Long get() = (level.toLong() shl LEVEL_SHIFT) or (row.toLong() shl ROW_SHIFT) or col.toLong()

    private companion object {
        const val LEVEL_SHIFT = 48
        const val ROW_SHIFT = 24
    }
}

/** A rectangle of whole pixels. */
internal data class PixelRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/**
 * Which tiles of a tall page are needed (ADR 0016). The picture is cut into squares of 512 decoded pixels, so at level L a tile
 * covers `512 * L` pixels of the picture. The level follows how large the page is drawn: a page drawn at its own size or larger
 * is level 1, and a page drawn at half its width is level 2. Only the tiles that touch the part of the page on screen, plus a
 * margin, are asked for, nearest to the middle of the view first.
 */
internal object TilePlan {
    /** The side of a tile in decoded pixels. */
    const val SIDE: Int = PageDecoding.TILE_SIDE

    /** The level for a picture [sourceWidth] pixels wide drawn [displayWidthPx] wide: the largest power of two that stays sharp. */
    fun level(
        sourceWidth: Int,
        displayWidthPx: Double,
    ): Int = PageDecoding.sampleSize(sourceWidth, ceil(displayWidthPx).toInt().coerceAtLeast(1))

    /** How many pixels of the picture a tile of [level] covers. */
    fun span(level: Int): Int = SIDE * level

    /**
     * The tiles of [level] that touch [view] (in the drawn page's pixels, so 0 to its displayed width and height) plus [marginPx] on
     * every side, for a picture of [sourceW] by [sourceH] drawn at [displayScale] drawn pixels per picture pixel.
     */
    fun visible(
        sourceW: Int,
        sourceH: Int,
        level: Int,
        displayScale: Double,
        view: FrameRect,
        marginPx: Double,
    ): List<TileSpec> {
        if (sourceW <= 0 || sourceH <= 0 || displayScale <= 0.0 || level < 1) return emptyList()
        val span = span(level)
        val cols = (sourceW + span - 1) / span
        val rows = (sourceH + span - 1) / span
        val left = ((view.left - marginPx) / displayScale).coerceIn(0.0, sourceW.toDouble())
        val right = ((view.right + marginPx) / displayScale).coerceIn(0.0, sourceW.toDouble())
        val top = ((view.top - marginPx) / displayScale).coerceIn(0.0, sourceH.toDouble())
        val bottom = ((view.bottom + marginPx) / displayScale).coerceIn(0.0, sourceH.toDouble())
        if (right <= left || bottom <= top) return emptyList()
        val firstCol = floor(left / span).toInt().coerceIn(0, cols - 1)
        val lastCol = floor((right - 1e-6) / span).toInt().coerceIn(firstCol, cols - 1)
        val firstRow = floor(top / span).toInt().coerceIn(0, rows - 1)
        val lastRow = floor((bottom - 1e-6) / span).toInt().coerceIn(firstRow, rows - 1)
        val centreX = (view.left + view.right) / 2 / displayScale
        val centreY = (view.top + view.bottom) / 2 / displayScale
        val tiles = ArrayList<TileSpec>((lastCol - firstCol + 1) * (lastRow - firstRow + 1))
        for (row in firstRow..lastRow) {
            for (col in firstCol..lastCol) {
                tiles += TileSpec(level, col, row, col * span, row * span, min(sourceW, (col + 1) * span), min(sourceH, (row + 1) * span))
            }
        }
        return tiles.sortedBy { abs((it.left + it.right) / 2.0 - centreX) + abs((it.top + it.bottom) / 2.0 - centreY) }
    }

    /**
     * Where [tile] draws, in whole pixels of the drawn page. Two tiles that meet share an edge because each edge is rounded from the
     * same number, so no seam opens between them.
     */
    fun dest(
        tile: TileSpec,
        displayScale: Double,
    ): PixelRect =
        PixelRect(
            left = (tile.left * displayScale).roundToInt(),
            top = (tile.top * displayScale).roundToInt(),
            right = max((tile.right * displayScale).roundToInt(), (tile.left * displayScale).roundToInt() + 1),
            bottom = max((tile.bottom * displayScale).roundToInt(), (tile.top * displayScale).roundToInt() + 1),
        )

    /** The levels to draw, coarse first, so a finer tile that has arrived covers the coarse one under it. */
    fun drawOrder(levels: Collection<Int>): List<Int> = levels.distinct().sortedDescending()
}
