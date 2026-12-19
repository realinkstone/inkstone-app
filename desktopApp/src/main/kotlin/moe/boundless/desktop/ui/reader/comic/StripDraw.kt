package moe.boundless.desktop.ui.reader.comic

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.skiaCanvas
import moe.boundless.core.model.reader.PageFit
import moe.boundless.desktop.reader.DecodedPage
import org.jetbrains.skia.Rect

/** The colours the pages are drawn over: the reader's background, the card of a page that is not there yet, and the ink on both. */
internal class PageColors(
    val background: Color,
    val ink: Color,
) {
    /** The card of a page waiting for its picture: the background, lifted a little toward the ink. */
    val card: Color = lerpToward(background, ink, CARD_SHARE)

    private companion object {
        const val CARD_SHARE = 0.07f

        fun lerpToward(
            from: Color,
            to: Color,
            share: Float,
        ): Color =
            Color(
                red = from.red + (to.red - from.red) * share,
                green = from.green + (to.green - from.green) * share,
                blue = from.blue + (to.blue - from.blue) * share,
                alpha = 1f,
            )
    }
}

/**
 * Draws the long strip: only the rows that touch the window, each from its geometry and the picture its page has. It reads the scroll,
 * the zoom, the pan and the layout while it draws, so a frame of scrolling redraws this and recomposes nothing.
 */
internal fun DrawScope.drawStrip(
    strip: StripController,
    painter: PagePainter,
    text: PlaceholderText,
    colors: PageColors,
) {
    // Reading the version makes a new layout draw again.
    @Suppress("UNUSED_VARIABLE")
    val version = strip.layoutVersion
    val scroll = strip.scroll
    val scale = strip.scale
    val panX = strip.panX
    val shift = strip.pullShift
    drawRect(colors.background)
    val geometry = strip.geometry ?: return
    val rows = strip.rows
    if (rows.isEmpty()) return
    val viewHeight = size.height / scale
    val settings = strip.settings
    val fit = StripLayout.fit(settings)
    val crop = CropPlan.of(settings, strip = true)
    val density = strip.density
    val side = strip.sideInsetPx.toFloat()
    val column = strip.columnWidthPx.toFloat()
    val portrait = size.width < size.height
    drawIntoCanvas { canvas ->
        val sk = canvas.skiaCanvas
        sk.save()
        sk.translate(panX, shift)
        sk.scale(scale, scale)
        sk.translate(0f, -scroll)
        var index = geometry.pageForOffset(scroll.toDouble())
        while (index < rows.size) {
            val top = geometry.offsetForPage(index).toFloat()
            if (top > scroll + viewHeight) break
            val row = rows[index]
            if (row is StripRow.Page) {
                val height = (StripLayout.slot(geometry, index) - strip.gapPx).toFloat()
                val slot = strip.store.existing(row.key)
                val page = slot?.page
                if (page != null) {
                    val wide = WidePages.treatment(settings, true, row.page, strip.learnedAspect(row.key), portrait)
                    drawPage(sk, painter, page, side, top, column, height, fit, crop, wide == WideTreatment.Rotate)
                } else {
                    with(PagePlaceholder) {
                        draw(
                            text = text,
                            slot = slot,
                            number = row.page + 1,
                            left = side,
                            top = top,
                            width = column,
                            height = height,
                            viewTop = scroll,
                            viewBottom = scroll + viewHeight,
                            density = density,
                            surface = colors.card,
                            ink = colors.ink,
                        )
                    }
                }
            }
            index++
        }
        sk.restore()
        painter.dim(sk, settings, size.width, size.height)
    }
}

private fun drawPage(
    canvas: org.jetbrains.skia.Canvas,
    painter: PagePainter,
    page: DecodedPage,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    fit: PageFit,
    crop: CropPlan,
    rotated: Boolean,
) {
    val draw = CropMath.draw(crop, null)
    val needsClip = fit == PageFit.None || draw != null || rotated
    if (needsClip) {
        canvas.save()
        canvas.clipRect(Rect.makeXYWH(left, top, width, height))
    }
    if (draw != null) {
        val pivotX = left + width * draw.pivotX.toFloat()
        val pivotY = top + height * draw.pivotY.toFloat()
        canvas.translate(pivotX, pivotY)
        canvas.scale(draw.scale.toFloat(), draw.scale.toFloat())
        canvas.translate(-pivotX, -pivotY)
    }
    if (rotated) {
        val frame = PageFrames.rotated(page.sourceWidth.toDouble(), page.sourceHeight.toDouble(), width.toDouble(), height.toDouble())
        val centreX = left + width / 2
        val centreY = top + height / 2
        canvas.save()
        canvas.translate(centreX, centreY)
        canvas.rotate(QUARTER_TURN)
        // The frame is the picture before the turn, centred, so it is drawn about the origin and the turn lays it down the box.
        val w = frame.width.toFloat()
        val h = frame.height.toFloat()
        painter.page(canvas, page, -w / 2, -h / 2, w / 2, h / 2)
        canvas.restore()
    } else {
        val frame =
            PageFrames.dest(
                fit,
                page.sourceWidth.toDouble(),
                page.sourceHeight.toDouble(),
                width.toDouble(),
                height.toDouble(),
                null,
            )
        painter.page(
            canvas,
            page,
            left + frame.left.toFloat(),
            top + frame.top.toFloat(),
            left + frame.right.toFloat(),
            top + frame.bottom.toFloat(),
        )
    }
    if (needsClip) canvas.restore()
}

private const val QUARTER_TURN = 90f
