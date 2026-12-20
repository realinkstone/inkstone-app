package moe.boundless.desktop.ui.reader.comic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.reader.EndOfChapterAlignment
import moe.boundless.core.model.reader.SmoothWheel
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.interactive
import moe.boundless.desktop.ui.reader.ReaderText
import moe.boundless.feature.reader.comic.flow.StitchedStrip
import kotlin.math.exp

/** The pointer on the long strip: the wheel scrolls it, Ctrl and the wheel zoom it, a drag moves it and a click goes to the holder. */
private class StripGestures(
    private val strip: StripController,
) : PageGestures {
    override fun wheel(
        notches: Float,
        ctrl: Boolean,
        x: Float,
        y: Float,
        precise: Boolean,
    ) {
        if (ctrl) {
            if (strip.settings.longStripPinchZoom) {
                val turn = notches * wheelUnitDp / SmoothWheel.NOTCH_DP
                strip.zoomBy(exp(-turn * ZOOM_PER_NOTCH), x.toDouble(), y.toDouble())
            }
            return
        }
        // The strip counts in notches of a fixed distance.
        strip.wheel((notches * wheelUnitDp / SmoothWheel.NOTCH_DP).toFloat(), smooth = !precise)
    }

    /** A sideways swipe moves a zoomed strip across. */
    override fun horizontalWheel(
        notches: Float,
        precise: Boolean,
    ) = strip.panAcross(-notches * wheelUnitDp)

    override fun touching(down: Boolean) = strip.touching(down)

    override fun drag(
        dx: Float,
        dy: Float,
    ) = strip.drag(dx, dy)

    override fun dragEnd(
        velocityX: Float,
        velocityY: Float,
        touch: Boolean,
    ) = strip.dragEnd(velocityY, glideOn = touch)

    override fun tap(
        x: Float,
        y: Float,
        secondary: Boolean,
        touch: Boolean,
    ) = strip.tap(x, y, secondary)

    override fun doubleTap(
        x: Float,
        y: Float,
    ) = strip.doubleTap(x.toDouble(), y.toDouble())

    override fun doubleTapZooms(
        x: Float,
        y: Float,
    ): Boolean {
        val w = strip.viewportW.coerceAtLeast(1)
        val h = strip.viewportH.coerceAtLeast(1)
        return TapZones.togglesChrome(strip.settings, x.toDouble() / w, y.toDouble() / h)
    }

    override fun pinch(
        factor: Float,
        x: Float,
        y: Float,
        dx: Float,
        dy: Float,
    ) {
        if (!strip.settings.longStripPinchZoom) return
        strip.zoomBy(factor.toDouble(), x.toDouble(), y.toDouble())
        strip.drag(dx, dy)
    }

    private companion object {
        const val ZOOM_PER_NOTCH = 0.12f
    }
}

/**
 * The long strip of the comic body. The pages are drawn in one canvas that reads the scroll while it draws, and the few rows that are
 * not pictures (the break between two chapters, the end of the last) are real controls laid over it at the place the strip puts them.
 */
@Composable
internal fun StripView(
    strip: StripController,
    colors: PageColors,
    modifier: Modifier = Modifier,
) {
    val painter = remember { PagePainter() }
    val measurer = rememberTextMeasurer()
    val text = remember(measurer) { PlaceholderText(measurer) }
    val density = LocalDensity.current.density
    painter.style(strip.settings)
    LaunchedEffect(strip) { strip.runMotion() }
    LaunchedEffect(strip) { strip.track() }
    val gestures = remember(strip) { StripGestures(strip) }
    val special by remember(strip) { derivedStateOf { strip.specialRowsView() } }
    Box(
        modifier
            .fillMaxSize()
            .semantics { contentDescription = ReaderText.STRIP_DESCRIPTION }
            .onSizeChanged { strip.resized(it.width, it.height, density) }
            .pageGestures(gestures),
    ) {
        Canvas(Modifier.fillMaxSize()) { drawStrip(strip, painter, text, colors) }
        for ((index, row) in special) {
            key(row.key) { StripRowOverlay(strip, index, row, colors) }
        }
    }
}

/**
 * The rows in view that are not pictures, each with its row. A stitched chapter can put its break at the index the end block had,
 * and comparing indexes alone left the old end block on screen.
 */
private fun StripController.specialRowsView(): List<Pair<Int, StripRow>> {
    @Suppress("UNUSED_VARIABLE")
    val version = layoutVersion
    return specialRowsInView().mapNotNull { index -> rows.getOrNull(index)?.let { index to it } }
}

@Composable
private fun StripRowOverlay(
    strip: StripController,
    index: Int,
    row: StripRow,
    colors: PageColors,
) {
    Box(
        Modifier
            // The size follows the layout of the strip, which learns the height of the pages as they decode: read when it is measured.
            .layout { measurable, _ ->
                @Suppress("UNUSED_VARIABLE")
                val version = strip.layoutVersion
                val width = strip.columnWidthPx.coerceAtLeast(1)
                val height = strip.rowHeight(index).toInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(width, height))
                layout(width, height) { placeable.place(0, 0) }
            }.graphicsLayer {
                @Suppress("UNUSED_VARIABLE")
                val version = strip.layoutVersion
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = strip.scale
                scaleY = strip.scale
                translationX = strip.panX + strip.sideInsetPx * strip.scale
                translationY = (strip.rowTop(index) - strip.scroll) * strip.scale + strip.pullShift
            },
        contentAlignment = Alignment.Center,
    ) {
        when (row) {
            is StripRow.Divider -> DividerCard(row, colors.ink)
            is StripRow.End -> EndCard(row, colors.ink, strip)
            is StripRow.Page -> Unit
        }
    }
}

/**
 * The break between two stitched chapters of Infinite Scroll, as on the phones: "END OF X" over a short bar, and the name of the
 * chapter that follows. The strip runs on into it by itself, so the break has no buttons; it is read as one sentence.
 */
@Composable
private fun DividerCard(
    row: StripRow.Divider,
    ink: Color,
) {
    val sentence = StitchedStrip.dividerText(row.ended, row.next)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).semantics(mergeDescendants = true) { contentDescription = sentence },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            ReaderText.endOf(row.ended).uppercase(),
            color = ink.copy(alpha = TEXT_ALPHA),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.14.em,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Box(Modifier.size(width = 40.dp, height = 3.dp).background(ink.copy(alpha = BAR_ALPHA), RoundedCornerShape(1.5.dp)))
        Spacer(Modifier.height(14.dp))
        Text(
            row.next,
            color = ink.copy(alpha = DIVIDER_TITLE_ALPHA),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EndCard(
    row: StripRow.End,
    ink: Color,
    strip: StripController,
) {
    val alignment =
        when (strip.settings.endOfChapterAlignment) {
            EndOfChapterAlignment.Left -> Alignment.Start
            EndOfChapterAlignment.Center -> Alignment.CenterHorizontally
            EndOfChapterAlignment.Right -> Alignment.End
        }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = alignment) {
        Text(ReaderText.endOf(row.label), color = ink.copy(alpha = TITLE_ALPHA), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        if (row.endsSeries) {
            Text(ReaderText.END_OF_SERIES, color = ink.copy(alpha = SERIES_ALPHA), fontSize = 13.sp)
        } else {
            val label = row.nextLabel ?: ReaderText.NEXT_CHAPTER_FALLBACK
            if (strip.settings.chapterNavigation.isPull) {
                Text("↑ " + ReaderText.pullUp(label), color = ink.copy(alpha = PROMPT_ALPHA), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
            }
            PillButton(ReaderText.next(label), ReaderText.next(label), ink) { strip.nextChapter() }
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    description: String,
    ink: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        Modifier
            .widthIn(min = 120.dp, max = 260.dp)
            .height(44.dp)
            .border(1.dp, ink.copy(alpha = OUTLINE_ALPHA), shape)
            .interactive(onClick, shape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        FitLabel(
            label,
            Modifier.padding(horizontal = 16.dp),
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
            color = ink.copy(alpha = BUTTON_ALPHA),
        )
    }
}

private const val TEXT_ALPHA = 0.54f
private const val BAR_ALPHA = 0.85f
private const val DIVIDER_TITLE_ALPHA = 0.95f
private const val TITLE_ALPHA = 0.7f
private const val SERIES_ALPHA = 0.38f
private const val PROMPT_ALPHA = 0.54f
private const val OUTLINE_ALPHA = 0.24f
private const val BUTTON_ALPHA = 0.7f
