package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.PagedFit
import moe.boundless.core.model.reader.StripGeometry
import moe.boundless.desktop.reader.PageDims
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The widths and heights of the long strip. The shared [StripGeometry] holds the arithmetic (offsets, the page at an offset, the
 * extent); this feeds it the learned page sizes and the fixed heights of the rows that are not pictures, all in pixels so every page
 * ends on a whole pixel and two pages meet without a seam.
 */
internal object StripLayout {
    /** A divider before its first measure, in dp. */
    const val DIVIDER_ESTIMATE_DP: Int = 168

    /** The end block before its first measure, in dp. */
    const val END_ESTIMATE_DP: Int = 240

    private const val AUTO_COLUMN_SHARE = 0.9
    private const val AUTO_COLUMN_MIN_DP = 600.0
    private const val AUTO_COLUMN_MAX_DP = 900.0

    /** The aspect of a page nobody has measured when no page has been. */
    private const val FALLBACK_ASPECT = StripGeometry.DEFAULT_FALLBACK_ASPECT

    /**
     * The side inset in dp that centres the strip in a large window held in landscape: a column of 90 percent of the height, held
     * to 600 to 900 dp. A phone, a portrait window and a square one have none.
     */
    fun autoInsetDp(
        widthDp: Double,
        heightDp: Double,
        large: Boolean,
    ): Double {
        if (!large || widthDp <= heightDp) return 0.0
        val column = (heightDp * AUTO_COLUMN_SHARE).coerceIn(AUTO_COLUMN_MIN_DP, AUTO_COLUMN_MAX_DP)
        return max(0.0, (widthDp - column) / 2)
    }

    /**
     * The inset on each side of a page: the reader's padding narrows the automatic column and never widens it, but it never squeezes
     * the column under [MIN_COLUMN_DP] (or the whole window, if narrower), so a padding chosen full screen still reads in a small window.
     */
    fun sideInsetDp(
        userPaddingDp: Double,
        autoInsetDp: Double,
        widthDp: Double,
    ): Double {
        val cap = max(autoInsetDp, (widthDp - MIN_COLUMN_DP) / 2)
        return max(autoInsetDp, minOf(userPaddingDp, cap)).coerceAtLeast(0.0)
    }

    /** The narrowest the reader's padding may make the strip, in dp. */
    const val MIN_COLUMN_DP: Double = 480.0

    /** How wide the pages lay out, never less than a pixel so a narrow window cannot divide by zero. */
    fun columnWidthPx(
        viewportWidthPx: Int,
        sideInsetPx: Int,
    ): Int = (viewportWidthPx - 2 * sideInsetPx).coerceAtLeast(1)

    /** The gap after every row in pixels: the page spacing in the gaps layout and none in the other. */
    fun gapPx(
        settings: ComicReaderSettings,
        density: Float,
    ): Int = (settings.stripGap * density).roundToInt().coerceAtLeast(0)

    /** How a strip page fits its row: the width, or its own pixels for Original Size. */
    fun fit(settings: ComicReaderSettings): PageFit = PagedFit.forLongStrip(settings.scaleType)

    /**
     * The aspect the row of a page is laid out with, or null while it is unknown. A page that is turned a quarter turn is laid out
     * as tall as it is wide, and Original Size is as tall as the picture is in pixels.
     */
    fun effectiveAspect(
        fit: PageFit,
        dims: PageDims?,
        columnWidthPx: Int,
        rotated: Boolean,
    ): Double? {
        if (dims == null || dims.width <= 0 || dims.height <= 0) return null
        return when {
            rotated -> dims.height.toDouble() / dims.width
            fit == PageFit.None -> columnWidthPx.toDouble() / dims.height
            else -> dims.aspect
        }
    }

    /**
     * The geometry of [rows] for a column of [columnWidthPx] with [gapPx] after every row. [aspectOf] is the learned aspect of a page
     * or null, and [heightOf] the pixel height of a divider or the end block. A page that is unknown takes the mean height of the pages
     * that are known, and the fixed rows are kept out of that mean.
     */
    fun geometry(
        rows: List<StripRow>,
        columnWidthPx: Int,
        gapPx: Int,
        aspectOf: (StripRow.Page) -> Double?,
        heightOf: (StripRow) -> Int,
    ): StripGeometry {
        val aspects = ArrayList<Double?>(rows.size)
        var knownHeight = 0.0
        var known = 0
        for (row in rows) {
            if (row is StripRow.Page) {
                val aspect = aspectOf(row)
                aspects += aspect
                if (aspect != null && aspect > 0) {
                    knownHeight += columnWidthPx / aspect
                    known++
                }
            } else {
                aspects += columnWidthPx.toDouble() / heightOf(row).coerceAtLeast(1)
            }
        }
        val unknown = if (known == 0) columnWidthPx / FALLBACK_ASPECT else knownHeight / known
        return StripGeometry(
            aspects = aspects,
            columnWidth = columnWidthPx.toDouble(),
            gap = gapPx.toDouble(),
            unknownHeight = unknown,
            devicePixelRatio = 1.0,
        )
    }

    /** The pixels row [index] takes in the list, its gap included. */
    fun slot(
        geometry: StripGeometry,
        index: Int,
    ): Int {
        if (index !in 0 until geometry.pageCount) return 0
        val end = if (index + 1 < geometry.pageCount) geometry.offsetForPage(index + 1) else geometry.totalExtent
        return (end - geometry.offsetForPage(index)).roundToInt()
    }

    /** The tops of the chapters of [rows] in the geometry's coordinates. */
    fun chapterTops(
        rows: List<StripRow>,
        geometry: StripGeometry,
    ): List<Double> = StripRows.chapterStarts(rows).map { geometry.offsetForPage(it) }
}
