package moe.boundless.desktop.ui.reader.comic

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.desktop.ui.reader.ReaderText
import kotlin.math.max
import kotlin.math.min

/** The text layouts of the placeholders, kept so a frame that draws the same words measures nothing. */
internal class PlaceholderText(
    private val measurer: TextMeasurer,
) {
    private val layouts =
        object : LinkedHashMap<String, TextLayoutResult>(CAPACITY, LOAD, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TextLayoutResult>): Boolean = size > CAPACITY
        }

    /** The layout of [text] in [style], at most [maxWidth] pixels wide. */
    fun layout(
        text: String,
        style: TextStyle,
        maxWidth: Int,
    ): TextLayoutResult =
        layouts.getOrPut("$maxWidth|${style.fontSize.value}|${style.fontWeight?.weight}|$text") {
            measurer.measure(
                text,
                style,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                constraints = Constraints(maxWidth = max(1, maxWidth)),
            )
        }

    private companion object {
        const val CAPACITY = 48
        const val LOAD = 0.75f
    }
}

/**
 * What a page shows until its picture is there: the card colour, the number of the page and how far it has got, or the reason it
 * failed with a Retry. The words sit in the middle of the part of the page that is on screen, so a page taller than the window still
 * says something.
 */
internal object PagePlaceholder {
    private const val BUTTON_WIDTH_DP = 112f
    private const val BUTTON_HEIGHT_DP = 36f
    private const val BUTTON_GAP_DP = 14f
    private const val BAR_HEIGHT_DP = 3f
    private const val BAR_WIDTH_DP = 140f
    private const val CORNER_DP = 6f
    private const val TITLE_ALPHA = 0.78f
    private const val DETAIL_ALPHA = 0.54f
    private const val BUTTON_ALPHA = 0.16f
    private const val TRACK_ALPHA = 0.14f

    private val TITLE = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    private val DETAIL = TextStyle(fontSize = 12.sp, textAlign = TextAlign.Center)
    private val BUTTON = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)

    /** The middle of what shows of a page whose box is [top] to [top] + [height], in the pixels the box is measured in. */
    private fun centreY(
        top: Float,
        height: Float,
        viewTop: Float,
        viewBottom: Float,
    ): Float {
        val from = max(top, viewTop)
        val to = min(top + height, viewBottom)
        return if (to > from) (from + to) / 2 else top + height / 2
    }

    /** The Retry button of a failed page, as the rectangle (left, top, right, bottom) it covers. */
    fun retryButton(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        viewTop: Float,
        viewBottom: Float,
        density: Float,
    ): FloatArray {
        val centre = centreY(top, height, viewTop, viewBottom)
        val buttonW = BUTTON_WIDTH_DP * density
        val buttonH = BUTTON_HEIGHT_DP * density
        val x = left + (width - buttonW) / 2
        val y = centre + BUTTON_GAP_DP * density
        return floatArrayOf(x, y, x + buttonW, y + buttonH)
    }

    /** Whether a click at ([x], [y]), in the pixels of the page's box, is on its Retry. */
    fun onRetry(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        density: Float,
        viewTop: Float = 0f,
        viewBottom: Float = height,
    ): Boolean {
        val button = retryButton(0f, 0f, width, height, viewTop, viewBottom, density)
        return x >= button[0] && x <= button[2] && y >= button[1] && y <= button[3]
    }

    /** Draws the placeholder of [slot] in the box ([left], [top]) of [width] by [height] pixels. */
    fun DrawScope.draw(
        text: PlaceholderText,
        slot: PageSlot?,
        number: Int,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        viewTop: Float,
        viewBottom: Float,
        density: Float,
        surface: Color,
        ink: Color,
    ) {
        drawRoundRect(surface, Offset(left, top), Size(width, height), CornerRadius(CORNER_DP * density))
        val phase = slot?.phase
        val centre = centreY(top, height, viewTop, viewBottom)
        val maxWidth = (width - 2 * BUTTON_GAP_DP * density).toInt()
        if (phase is PagePhase.Failed) {
            val title = text.layout(ReaderText.pageError(number, phase.kind), TITLE, maxWidth)
            drawText(
                title,
                ink.copy(alpha = TITLE_ALPHA),
                Offset(
                    left + (width - title.size.width) / 2f,
                    centre - title.size.height - 2 * density,
                ),
            )
            val button = retryButton(left, top, width, height, viewTop, viewBottom, density)
            drawRoundRect(
                ink.copy(alpha = BUTTON_ALPHA),
                Offset(button[0], button[1]),
                Size(button[2] - button[0], button[3] - button[1]),
                CornerRadius((button[3] - button[1]) / 2),
            )
            val label = text.layout(ReaderText.RETRY, BUTTON, maxWidth)
            drawText(
                label,
                ink,
                Offset(
                    button[0] + (button[2] - button[0] - label.size.width) / 2f,
                    button[1] + (button[3] - button[1] - label.size.height) / 2f,
                ),
            )
            return
        }
        val title = text.layout(ReaderText.pageLoading(number), TITLE, maxWidth)
        drawText(
            title,
            ink.copy(alpha = TITLE_ALPHA),
            Offset(
                left + (width - title.size.width) / 2f,
                centre - title.size.height - 2 * density,
            ),
        )
        val transfer = (phase as? PagePhase.Loading)?.transfer
        if (transfer != null && transfer.loaded > 0) {
            val readout = text.layout(PageTransfer.readout(transfer.loaded, transfer.total), DETAIL, maxWidth)
            drawText(readout, ink.copy(alpha = DETAIL_ALPHA), Offset(left + (width - readout.size.width) / 2f, centre + 2 * density))
            val share = PageTransfer.fraction(transfer.loaded, transfer.total)
            if (share != null) {
                val barW = BAR_WIDTH_DP * density
                val barH = BAR_HEIGHT_DP * density
                val barX = left + (width - barW) / 2
                val barY = centre + readout.size.height + 8 * density
                drawRoundRect(ink.copy(alpha = TRACK_ALPHA), Offset(barX, barY), Size(barW, barH), CornerRadius(barH / 2))
                drawRoundRect(ink.copy(alpha = TITLE_ALPHA), Offset(barX, barY), Size(barW * share, barH), CornerRadius(barH / 2))
            }
        }
    }
}
