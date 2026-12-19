package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.TintBlendMode
import moe.boundless.desktop.reader.DecodedPage
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorFilter
import org.jetbrains.skia.ColorMatrix
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import kotlin.math.roundToInt

/**
 * Draws decoded pages onto a Skia canvas. One painter is kept for the life of a reader, so a frame allocates nothing for the pages it
 * draws. The colour filter of the settings (brightness, contrast, saturation, grayscale, invert, paper) is on the paint, the way Android
 * puts a `ColorMatrixColorFilter` on every page.
 */
internal class PagePainter {
    private val paint = Paint()
    private val dimmer = Paint()
    private var matrix: FloatArray? = null
    private val mipmap = FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)
    private val linear = FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE)

    /** Puts the colour filter of [settings] on the paint. A change of the settings that leaves the matrix alone costs nothing. */
    fun style(settings: ComicReaderSettings) {
        val next = PageColorMatrix.of(settings)
        if (next.contentEquals(matrix)) return
        matrix = next
        paint.colorFilter =
            next?.let { values ->
                // The shared matrix keeps its offsets in 0 to 255, as Android's does. Skia wants them in 0 to 1.
                val unit = values.copyOf()
                for (row in 0 until ROWS) unit[row * COLUMNS + OFFSET] = values[row * COLUMNS + OFFSET] / BYTE
                ColorFilter.makeMatrix(ColorMatrix(unit))
            }
    }

    /**
     * Draws [page] filling ([left], [top]) to ([right], [bottom]). [from] and [to] are the part of the page's width to draw, 0 to 1,
     * for the half of a split page. A tall page is drawn as one piece per band, with the edges rounded to the same pixel so none opens.
     */
    fun page(
        canvas: Canvas,
        page: DecodedPage,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        from: Float = 0f,
        to: Float = 1f,
    ) {
        val height = page.height.toFloat()
        val scaleY = (bottom - top) / height
        val minifying = (right - left) < page.width * (to - from) * MINIFY_BELOW
        val srcLeft = page.width * from
        val srcRight = page.width * to
        for (band in page.bands) {
            val bandTop = if (band.top == 0) top else (top + band.top * scaleY).roundToInt().toFloat()
            val bandBottom =
                if (band.top + band.height >=
                    page.height
                ) {
                    bottom
                } else {
                    (top + (band.top + band.height) * scaleY).roundToInt().toFloat()
                }
            if (bandBottom <= bandTop) continue
            if (minifying) {
                canvas.drawImageRect(
                    band.image,
                    srcLeft,
                    0f,
                    srcRight,
                    band.height.toFloat(),
                    left,
                    bandTop,
                    right,
                    bandBottom,
                    mipmap,
                    paint,
                    true,
                )
            } else {
                canvas.drawImageRect(
                    band.image,
                    srcLeft,
                    0f,
                    srcRight,
                    band.height.toFloat(),
                    left,
                    bandTop,
                    right,
                    bandBottom,
                    linear,
                    paint,
                    true,
                )
            }
        }
    }

    /** Lays the dimmer of the settings over the rectangle, with the blend mode it asks for. */
    fun dim(
        canvas: Canvas,
        settings: ComicReaderSettings,
        width: Float,
        height: Float,
    ) {
        val plan = OverlayPlan.dimmer(settings) ?: return
        dimmer.color = plan.argb
        dimmer.blendMode = blendOf(plan.blend)
        canvas.drawRect(Rect.makeWH(width, height), dimmer)
    }

    private fun blendOf(mode: TintBlendMode): BlendMode =
        when (mode) {
            TintBlendMode.Normal -> BlendMode.SRC_OVER
            TintBlendMode.Multiply -> BlendMode.MULTIPLY
            TintBlendMode.Screen -> BlendMode.SCREEN
            TintBlendMode.Overlay -> BlendMode.OVERLAY
            TintBlendMode.Difference -> BlendMode.DIFFERENCE
            TintBlendMode.Saturation -> BlendMode.SATURATION
        }

    private fun FloatArray?.contentEquals(other: FloatArray?): Boolean =
        if (this == null || other == null) this === other else this.contentEquals(other)

    private companion object {
        const val ROWS = 4
        const val COLUMNS = 5
        const val OFFSET = 4
        const val BYTE = 255f

        // A page drawn smaller than this share of its decoded width is minified, which wants the mipmaps to look right.
        const val MINIFY_BELOW = 0.9f
    }
}
