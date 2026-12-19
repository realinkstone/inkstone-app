package moe.boundless.core.model.reader

/** How a paged page fits its cell: [Fit] and, for a page taller than the screen, the full height to pan over. */
public data class PagedPageFit(
    val fit: PageFit,
    val panHeight: Double?,
)

/** The few ways a picture is fitted into a box. */
public enum class PageFit {
    Contain,
    Fill,
    FitWidth,
    FitHeight,
    None,
}

/** The scale rules of the paged modes and the long strip (ported from `_pagedFit`, `_pagedPageFit` and `_longStripFit`). */
public object PagedFit {
    /** A page at most this much too tall is not worth a pan step on Fit Width: a tablet shows it whole. */
    public const val FIT_WIDTH_SLACK: Double = 1.1

    /** The same slack for Smart Fit. */
    public const val SMART_FIT_SLACK: Double = 1.15

    /** The plain fit of a scale type, for every type except Smart Fit (which needs the picture's size). */
    public fun of(scaleType: ScaleType): PageFit =
        when (scaleType) {
            ScaleType.FullScreen -> PageFit.Contain
            ScaleType.Stretch -> PageFit.Fill
            ScaleType.FitWidth -> PageFit.FitWidth
            ScaleType.FitHeight -> PageFit.FitHeight
            ScaleType.OriginalSize -> PageFit.None
            ScaleType.SmartFit -> PageFit.Contain
        }

    /** A long strip has no screen height to fit, so every type fits the width; Original Size is the one real exception. */
    public fun forLongStrip(scaleType: ScaleType): PageFit = if (scaleType == ScaleType.OriginalSize) PageFit.None else PageFit.FitWidth

    /**
     * Fit Width or Smart Fit for one paged page. A page that fits at full width is fitted (Smart Fit fits its height). A
     * page a little too tall is trimmed only where [trim] keeps a phone's slightly tall page as it was. A taller one pans
     * when [canPan] (not in the vertical mode) and otherwise is contained.
     */
    public fun forPaged(
        scaleType: ScaleType,
        aspect: Double?,
        cellWidth: Double,
        cellHeight: Double,
        canPan: Boolean,
        trim: Boolean,
    ): PagedPageFit {
        if (aspect == null || aspect <= 0 || cellWidth <= 0 || cellHeight <= 0) return PagedPageFit(PageFit.Contain, null)
        val smart = scaleType == ScaleType.SmartFit
        val fullWidthHeight = cellWidth / aspect
        if (fullWidthHeight <= cellHeight + 0.5) return PagedPageFit(if (smart) PageFit.FitHeight else PageFit.FitWidth, null)
        val slack = if (smart) SMART_FIT_SLACK else FIT_WIDTH_SLACK
        if (fullWidthHeight <= cellHeight * slack) return PagedPageFit(if (trim) PageFit.FitWidth else PageFit.Contain, null)
        if (!canPan) return PagedPageFit(PageFit.Contain, null)
        return PagedPageFit(PageFit.FitWidth, fullWidthHeight)
    }
}
