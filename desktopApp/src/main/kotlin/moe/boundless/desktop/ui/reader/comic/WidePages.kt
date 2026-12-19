package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ZoomTransform

/** What a wide page (a scanned double spread) gets. */
internal enum class WideTreatment {
    /** Drawn like any other page. */
    None,

    /** Turned a quarter turn, in a window taller than it is wide. */
    Rotate,

    /** Zoomed to its wide target about the reading direction's edge. */
    AutoZoom,
}

/** The wide page rules of the paged modes and of the long strip, which have their own switches. */
internal object WidePages {
    /**
     * The treatment of the page at [page] with [aspect]. The first page is a cover or a banner and is never treated, a page is wide
     * only above `ZoomTransform.WIDE_PAGE_ASPECT`, and Rotate wins over Auto Zoom, as in the Flutter reader. [portrait] is whether the
     * cell is taller than it is wide (the window, for a strip).
     */
    fun treatment(
        settings: ComicReaderSettings,
        strip: Boolean,
        page: Int,
        aspect: Double?,
        portrait: Boolean,
    ): WideTreatment {
        if (page <= 0 || aspect == null || aspect <= ZoomTransform.WIDE_PAGE_ASPECT) return WideTreatment.None
        val rotate = if (strip) settings.longStripRotateWidePages else settings.pagedRotateWidePages
        val zoom = if (strip) settings.longStripAutoZoomWidePages else settings.pagedAutoZoomWidePages
        return when {
            rotate && portrait -> WideTreatment.Rotate
            zoom -> WideTreatment.AutoZoom
            else -> WideTreatment.None
        }
    }

    /** The zoom a wide page starts at in a cell of [w] by [h]. */
    fun autoZoom(
        settings: ComicReaderSettings,
        aspect: Double,
        w: Double,
        h: Double,
    ): ZoomTransform =
        ZoomTransform.anchoredWideZoom(
            target = ZoomTransform.wideZoomTarget(aspect),
            anchorFraction = ZoomTransform.zoomAnchorFraction(settings.zoomStartPosition, settings.readingMode),
            cellWidth = w,
            cellHeight = h,
        )

    /** Whether a wide page's auto zoom leaves the pan locked: only Pan Wide Images lets a finger move it. */
    fun panLocked(
        settings: ComicReaderSettings,
        strip: Boolean,
    ): Boolean = !(if (strip) settings.longStripPanWideImages else settings.pagedPanWideImages)
}
