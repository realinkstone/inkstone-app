package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.StripGeometry
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.comic.flow.StripChapterRange

/**
 * The numbers of a `ComicViewport`, from what the views measured. A strip reports geometry in dp: the extent is the most it can
 * scroll (its content less its viewport, 0 when the content fits) and the offset is where it is. It never reports a share of the
 * chapter, because the holder derives the progress from these and so reads a paged and a scrolled comic by one rule on every
 * platform.
 */
internal object ViewportMath {
    /** The scroll offset in pixels when the first visible row is [anchorRow] and its top is [anchorTopPx] from the viewport top. */
    fun stripOffsetPx(
        geometry: StripGeometry,
        anchorRow: Int,
        anchorTopPx: Int,
    ): Double = (geometry.offsetForPage(anchorRow) - anchorTopPx).coerceAtLeast(0.0)

    /** The most a strip scrolls: the whole strip less one viewport, never below 0. */
    fun stripExtentPx(
        geometry: StripGeometry,
        viewportHeightPx: Int,
    ): Double = (geometry.totalExtent - viewportHeightPx).coerceAtLeast(0.0)

    /** The report of a strip. [rangePx] is where the chapter in view runs on a stitched strip, null on a strip of one chapter. */
    fun strip(
        chapterId: String,
        page: Int,
        extentPx: Double,
        offsetPx: Double,
        density: Float,
        lastPageDecoded: Boolean,
        rangePx: StripChapterRange? = null,
    ): ReaderEvent.ComicViewport =
        ReaderEvent.ComicViewport(
            chapterId = chapterId,
            page = page,
            cell = 0,
            cellCount = 0,
            extent = extentPx / density,
            offset = offsetPx / density,
            lastPageDecoded = lastPageDecoded,
            chapterStart = rangePx?.let { it.start / density } ?: -1.0,
            chapterExtent = rangePx?.let { it.extent / density } ?: -1.0,
        )

    /** The report of a paged layout: the cell on screen and how many there are, with no scroll geometry. */
    fun paged(
        chapterId: String,
        page: Int,
        cell: Int,
        cellCount: Int,
        lastPageDecoded: Boolean,
        pageSpan: Int = 1,
    ): ReaderEvent.ComicViewport =
        ReaderEvent.ComicViewport(
            chapterId = chapterId,
            page = page,
            cell = cell,
            cellCount = cellCount.coerceAtLeast(1),
            lastPageDecoded = lastPageDecoded,
            pageSpan = pageSpan,
        )
}
