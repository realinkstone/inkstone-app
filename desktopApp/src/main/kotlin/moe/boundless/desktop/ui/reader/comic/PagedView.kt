package moe.boundless.desktop.ui.reader.comic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.SmoothWheel
import moe.boundless.desktop.ui.reader.ReaderText
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Rect
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor

/** The pointer on the pager: the wheel turns pages, Ctrl and the wheel zoom, a drag pans or swipes, a click goes to the holder. */
private class PagedGestures(
    private val paged: PagedController,
) : PageGestures {
    override fun wheel(
        notches: Float,
        ctrl: Boolean,
        x: Float,
        y: Float,
        precise: Boolean,
    ) {
        if (ctrl) {
            val turn = notches * wheelUnitDp / SmoothWheel.NOTCH_DP
            paged.zoomBy(exp(-turn * ZOOM_PER_NOTCH), x.toDouble(), y.toDouble())
        } else {
            paged.wheel(notches, precise, wheelUnitDp)
        }
    }

    override fun horizontalWheel(
        notches: Float,
        precise: Boolean,
    ) = paged.horizontalWheel(notches, precise, wheelUnitDp)

    override fun touching(down: Boolean) = paged.touching(down)

    override fun drag(
        dx: Float,
        dy: Float,
    ) = paged.drag(dx, dy)

    override fun dragEnd(
        velocityX: Float,
        velocityY: Float,
        touch: Boolean,
    ) = paged.dragEnd(velocityX, velocityY, touch)

    override fun tap(
        x: Float,
        y: Float,
        secondary: Boolean,
        touch: Boolean,
    ) = paged.tap(x, y, secondary)

    override fun doubleTap(
        x: Float,
        y: Float,
    ) = paged.doubleTap(x, y)

    override fun doubleTapZooms(
        x: Float,
        y: Float,
    ): Boolean = paged.togglesChrome(x, y)

    override fun pinch(
        factor: Float,
        x: Float,
        y: Float,
        dx: Float,
        dy: Float,
    ) {
        paged.zoomBy(factor.toDouble(), x.toDouble(), y.toDouble())
        paged.pan(dx, dy)
    }

    private companion object {
        const val ZOOM_PER_NOTCH = 0.12f
    }
}

/** The pager of the comic body: the cell on show, and the one it is sliding to or from, drawn in one canvas. */
@Composable
internal fun PagedView(
    paged: PagedController,
    colors: PageColors,
    modifier: Modifier = Modifier,
) {
    val painter = remember { PagePainter() }
    val measurer = rememberTextMeasurer()
    val text = remember(measurer) { PlaceholderText(measurer) }
    val density = LocalDensity.current.density
    painter.style(paged.settings)
    LaunchedEffect(paged) { paged.runMotion() }
    LaunchedEffect(paged) { paged.track() }
    val gestures = remember(paged) { PagedGestures(paged) }
    Box(
        modifier
            .fillMaxSize()
            .semantics { contentDescription = ReaderText.STRIP_DESCRIPTION }
            .onSizeChanged { paged.resized(it.width, it.height, density) }
            .pageGestures(gestures),
    ) {
        Canvas(Modifier.fillMaxSize()) { drawPaged(paged, painter, text, colors) }
    }
}

/** Draws the cells that touch the window: the one on show with its zoom, and its neighbour while the pager is between two. */
internal fun DrawScope.drawPaged(
    paged: PagedController,
    painter: PagePainter,
    text: PlaceholderText,
    colors: PageColors,
) {
    @Suppress("UNUSED_VARIABLE")
    val version = paged.layoutVersion
    val position = paged.position
    val scale = paged.zoomScale
    val zoomX = paged.zoomX
    val zoomY = paged.zoomY
    drawRect(colors.background)
    val cells = paged.cells
    if (cells.isEmpty()) return
    val width = size.width
    val height = size.height
    val vertical = paged.isVertical
    val direction = if (paged.isReverse) -1f else 1f
    val extent = if (vertical) height else width
    val on = paged.current
    val low = floor(position).toInt()
    val high = ceil(position).toInt()
    val between = high != low
    val share = PageDepth.share(position)
    drawIntoCanvas { canvas ->
        val sk = canvas.skiaCanvas
        // Between two cells the one underneath is drawn first, partway out and dark, and the one on top slides across it.
        for (pass in 0..1) {
            if (pass == 1 && !between) break
            val index = if (pass == 0) high else low
            val cell = cells.getOrNull(index) ?: continue
            val shift =
                when {
                    !between -> (index - position) * extent * direction
                    pass == 0 -> PageDepth.underShift(extent, share, direction)
                    else -> PageDepth.topShift(extent, share, direction)
                }
            // The page on top is opaque over its own box, so the one underneath does not show through its margins.
            if (between &&
                pass == 1
            ) {
                drawRect(colors.background, if (vertical) Offset(0f, shift) else Offset(shift, 0f), Size(width, height))
            }
            sk.save()
            sk.clipRect(Rect.makeWH(width, height))
            if (vertical) sk.translate(0f, shift) else sk.translate(shift, 0f)
            if (index == on && (scale != 1f || zoomX != 0f || zoomY != 0f)) {
                sk.translate(zoomX, zoomY)
                sk.scale(scale, scale)
            }
            drawCell(sk, paged, painter, text, colors, cell, width, height)
            sk.restore()
            if (between && pass == 0) drawRect(Color.Black.copy(alpha = PageDepth.dimAlpha(share)))
        }
        if (between && cells.getOrNull(low) != null && cells.getOrNull(high) != null) {
            drawEdge(vertical, direction, share, extent, if (vertical) width else height, paged.density)
        }
        painter.dim(sk, paged.settings, width, height)
    }
}

/** The soft shadow that rides on the edge of the page on top, over the page underneath. */
private fun DrawScope.drawEdge(
    vertical: Boolean,
    direction: Float,
    share: Float,
    extent: Float,
    cross: Float,
    density: Float,
) {
    val alpha = PageDepth.edgeAlpha(share)
    if (alpha <= 0f) return
    val edge = PageDepth.EDGE_DP * density
    val shift = PageDepth.topShift(extent, share, direction)
    val forward = direction > 0f
    val dark = Color.Black.copy(alpha = alpha)
    val clear = Color.Black.copy(alpha = 0f)
    val colors = if (forward) listOf(dark, clear) else listOf(clear, dark)
    // The strip begins where the page on top ends: past its far edge, or before its near edge on a reverse pager.
    val from = if (forward) extent + shift else shift - edge
    if (vertical) {
        translate(top = from) { drawRect(Brush.verticalGradient(colors, 0f, edge), size = Size(cross, edge)) }
    } else {
        translate(left = from) { drawRect(Brush.horizontalGradient(colors, 0f, edge), size = Size(edge, cross)) }
    }
}

private fun DrawScope.drawCell(
    canvas: Canvas,
    paged: PagedController,
    painter: PagePainter,
    text: PlaceholderText,
    colors: PageColors,
    cell: PagedCell,
    width: Float,
    height: Float,
) {
    val boxLeft = paged.insetX
    val boxTop = paged.insetY
    val boxW = width - 2 * paged.insetX
    val boxH = height - 2 * paged.insetY
    if (cell.pages.size == 1) {
        drawOne(canvas, paged, painter, text, colors, cell, 0, boxLeft, boxTop, boxW, boxH, ALIGN_CENTRE)
        return
    }
    val half = boxW / 2
    for (column in 0..1) {
        val index = if (paged.isReverse) 1 - column else column
        // The two pages meet at the spine like a book: the left one against the right edge of its half, the right one against the left.
        drawOne(
            canvas,
            paged,
            painter,
            text,
            colors,
            cell,
            index,
            boxLeft + column * half,
            boxTop,
            half,
            boxH,
            if (column ==
                0
            ) {
                ALIGN_END
            } else {
                ALIGN_START
            },
        )
    }
}

private fun DrawScope.drawOne(
    canvas: Canvas,
    paged: PagedController,
    painter: PagePainter,
    text: PlaceholderText,
    colors: PageColors,
    cell: PagedCell,
    index: Int,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    align: Int,
) {
    val key = StripRow.pageKey(cell.chapterId, cell.pages[index])
    val slot = paged.store.existing(key)
    val page = slot?.page
    if (page == null) {
        with(PagePlaceholder) {
            draw(
                text = text,
                slot = slot,
                number = cell.pages[index] + 1,
                left = left,
                top = top,
                width = width,
                height = height,
                viewTop = top,
                viewBottom = top + height,
                density = paged.density,
                surface = colors.card,
                ink = colors.ink,
            )
        }
        return
    }
    val settings = paged.settings
    val crop = CropMath.draw(CropPlan.of(settings, strip = false), null)
    val whole = cell.half == PageHalf.Whole
    val from = if (cell.half == PageHalf.Right) HALF else 0f
    val to = if (cell.half == PageHalf.Left) HALF else 1f
    val imageW = page.sourceWidth * (to - from).toDouble()
    val imageH = page.sourceHeight.toDouble()
    val fit = paged.fitOf(cell, index, width.toDouble(), height.toDouble())
    val aspect = paged.learnedAspect(key)
    val rotated =
        whole && !cell.isSpread &&
            WidePages.treatment(settings, false, cell.pages[index], aspect, width < height) == WideTreatment.Rotate
    canvas.save()
    if (crop != null) canvas.clipRect(Rect.makeXYWH(left, top, width, height))
    if (crop != null) {
        val pivotX = left + width * crop.pivotX.toFloat()
        val pivotY = top + height * crop.pivotY.toFloat()
        canvas.translate(pivotX, pivotY)
        canvas.scale(crop.scale.toFloat(), crop.scale.toFloat())
        canvas.translate(-pivotX, -pivotY)
    }
    if (rotated) {
        val frame = PageFrames.rotated(imageW, imageH, width.toDouble(), height.toDouble())
        canvas.translate(left + width / 2, top + height / 2)
        canvas.rotate(QUARTER_TURN)
        val w = frame.width.toFloat()
        val h = frame.height.toFloat()
        painter.page(canvas, page, -w / 2, -h / 2, w / 2, h / 2, from, to)
    } else {
        val box = PageFrames.dest(fit.fit, imageW, imageH, width.toDouble(), height.toDouble(), fit.panHeight)
        var shift = 0f
        if (align == ALIGN_END) {
            shift = (width - box.right).toFloat()
        } else if (align == ALIGN_START) {
            shift = -box.left.toFloat()
        }
        painter.page(
            canvas,
            page,
            left + box.left.toFloat() + shift,
            top + box.top.toFloat(),
            left + box.right.toFloat() + shift,
            top + box.bottom.toFloat(),
            from,
            to,
        )
    }
    canvas.restore()
}

private const val ALIGN_CENTRE = 0
private const val ALIGN_END = 1
private const val ALIGN_START = 2
private const val HALF = 0.5f
private const val QUARTER_TURN = 90f
