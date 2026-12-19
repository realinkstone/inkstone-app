package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.PageFit
import kotlin.math.max
import kotlin.math.min

/** A rectangle in the pixels of a view. */
internal data class FrameRect(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    /** Width. */
    val width: Double get() = right - left

    /** Height. */
    val height: Double get() = bottom - top
}

/** Where a picture draws in the box of its cell or row, for each of the fits of `PagedFit`. */
internal object PageFrames {
    /**
     * The rectangle a picture of [imageW] by [imageH] (its own pixels, whatever size it was decoded at) fills in a box of [boxW] by
     * [boxH]. It may reach past the box, which the view clips. Fit Width centres a page a little too tall, and a page that pans
     * ([panHeight] given) starts at the top so the pan reveals the rest. Original Size is one picture pixel to one device pixel.
     */
    fun dest(
        fit: PageFit,
        imageW: Double,
        imageH: Double,
        boxW: Double,
        boxH: Double,
        panHeight: Double?,
    ): FrameRect {
        if (imageW <= 0 || imageH <= 0 || boxW <= 0 || boxH <= 0) return FrameRect(0.0, 0.0, boxW, boxH)
        return when (fit) {
            PageFit.Fill -> {
                FrameRect(0.0, 0.0, boxW, boxH)
            }

            PageFit.Contain -> {
                centred(imageW * min(boxW / imageW, boxH / imageH), imageH * min(boxW / imageW, boxH / imageH), boxW, boxH)
            }

            PageFit.FitWidth -> {
                val height = imageH * boxW / imageW
                val top = if (panHeight != null) 0.0 else (boxH - height) / 2
                FrameRect(0.0, top, boxW, top + height)
            }

            PageFit.FitHeight -> {
                centred(imageW * boxH / imageH, boxH, boxW, boxH, top = 0.0)
            }

            PageFit.None -> {
                centred(imageW, imageH, boxW, boxH)
            }
        }
    }

    /**
     * The rectangle a wide page draws in after the canvas is turned a quarter turn about the centre of the box. The turned picture is
     * [imageH] wide and [imageW] tall, and it is fitted whole, so a scanned spread reads in a portrait window without losing an edge.
     */
    fun rotated(
        imageW: Double,
        imageH: Double,
        boxW: Double,
        boxH: Double,
    ): FrameRect {
        if (imageW <= 0 || imageH <= 0 || boxW <= 0 || boxH <= 0) return FrameRect(0.0, 0.0, boxW, boxH)
        val scale = min(boxW / imageH, boxH / imageW)
        return centred(imageW * scale, imageH * scale, boxW, boxH)
    }

    /** The overflow of a page that pans: how much taller than the box it is. */
    fun overflow(
        panHeight: Double?,
        boxH: Double,
    ): Double = if (panHeight == null) 0.0 else max(0.0, panHeight - boxH)

    private fun centred(
        w: Double,
        h: Double,
        boxW: Double,
        boxH: Double,
        top: Double = (boxH - h) / 2,
    ): FrameRect {
        val left = (boxW - w) / 2
        return FrameRect(left, top, left + w, top + h)
    }
}
