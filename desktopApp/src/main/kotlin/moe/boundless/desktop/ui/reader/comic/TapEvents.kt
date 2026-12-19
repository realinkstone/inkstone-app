package moe.boundless.desktop.ui.reader.comic

import moe.boundless.feature.reader.ReaderEvent

/** The `Tap` the renderer sends. The holder resolves the zone, so the point is a share of the viewport, never of the page. */
internal object TapEvents {
    /**
     * A tap at ([x], [y]) in a viewport of [width] by [height] pixels. A tall page that fills many screens still resolves against the
     * viewport, so the middle of the screen is the middle zone wherever the page happens to be.
     */
    fun tap(
        x: Float,
        y: Float,
        width: Int,
        height: Int,
        longTap: Boolean = false,
        secondary: Boolean = false,
        chapterId: String? = null,
        page: Int? = null,
    ): ReaderEvent.Tap =
        ReaderEvent.Tap(
            x = fraction(x, width),
            y = fraction(y, height),
            longTap = longTap,
            chapterId = chapterId,
            page = page,
            secondary = secondary,
        )

    private fun fraction(
        value: Float,
        extent: Int,
    ): Double = if (extent <= 0) 0.5 else (value.toDouble() / extent).coerceIn(0.0, 1.0)
}
