package moe.boundless.kmp.reader.comic

import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import moe.boundless.core.model.translation.Plate
import moe.boundless.core.model.translation.TextMetrics
import moe.boundless.core.model.translation.TranslationPlates
import kotlin.math.floor
import kotlin.math.max

/**
 * The text of a translated page: measuring it for the shared fit, and laying out a plate's words for drawing. Both use one bold face and
 * the line height the shared layout was solved with, so what was fitted is what is drawn. Sizes are pixels.
 */
internal class PlateText : TextMetrics {
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }

    override fun heightOf(
        text: String,
        size: Double,
        width: Double,
    ): Double = build(text, size, width, rtl = false, maxLines = Int.MAX_VALUE, ellipsize = false).height.toDouble()

    override fun widthOf(
        piece: String,
        size: Double,
    ): Double {
        paint.textSize = size.toFloat()
        return paint.measureText(piece).toDouble()
    }

    /** The words of [plate], laid out in its text box and centered, ending in an ellipsis when even the smallest size did not fit. */
    fun layoutOf(plate: Plate): StaticLayout {
        val size = plate.fontSize
        val maxLines =
            if (plate.truncated) {
                max(
                    1,
                    floor(plate.textBox.height / (size * TranslationPlates.LINE_HEIGHT)).toInt(),
                )
            } else {
                Int.MAX_VALUE
            }
        return build(plate.text, size, plate.textBox.width, plate.rtl, maxLines, plate.truncated, plate.ink)
    }

    private fun build(
        text: String,
        size: Double,
        width: Double,
        rtl: Boolean,
        maxLines: Int,
        ellipsize: Boolean,
        color: Int = 0,
    ): StaticLayout {
        val ink = TextPaint(paint)
        ink.textSize = size.toFloat()
        ink.color = color
        val natural = ink.fontMetrics.let { it.descent - it.ascent }
        val extra = (size * TranslationPlates.LINE_HEIGHT).toFloat() - natural
        val builder =
            StaticLayout
                .Builder
                .obtain(text, 0, text.length, ink, max(1, width.toInt()))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(extra, 1f)
                .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
        if (maxLines != Int.MAX_VALUE) builder.setMaxLines(maxLines)
        if (ellipsize) builder.setEllipsize(TextUtils.TruncateAt.END)
        return builder.build()
    }
}
