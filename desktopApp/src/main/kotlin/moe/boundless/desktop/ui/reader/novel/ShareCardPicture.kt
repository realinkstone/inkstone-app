package moe.boundless.desktop.ui.reader.novel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate
import moe.boundless.feature.reader.ShareCardRequest
import moe.boundless.ui.app.reader.ShareCardChoice
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The Share as Card picture on the desktop: a 360 unit wide card in the editor's template, font and page, drawn with the text engine
 * so the preview and the PNG that is saved are the same card. The words and sizes come from [ExcerptCard]; this only places them.
 */
internal object ShareCardPicture {
    private const val PAD_LEFT = 30.0
    private const val PAD_TOP = 34.0
    private const val PAD_BOTTOM = 26.0
    private const val BAR_W = 38.0
    private const val BAR_H = 4.0
    private const val BAR_GAP = 22.0
    private const val RULE_W = 120.0
    private const val RULE_H = 14.0
    private const val RULE_GAP = 22.0
    private const val MARGIN_W = 4.0
    private const val MARGIN_GAP = 16.0
    private const val BODY_GAP = 26.0
    private const val BODY_GAP_CENTERED = 22.0
    private const val FOOTER_GAP = 14.0
    private const val NAME_GAP = 4.0
    private const val FOOTER_SIZE = 12.5
    private const val FOOTER_LINE = 1.35
    private const val BRAND_GAP = 10.0
    private const val BRAND = "Inkstone"
    private const val MUTED = 0.62f
    private const val DIVIDER = 0.14f
    private const val RULE_INK = 0.5f
    private const val DIAMOND = 5f
    private const val RULE_HOLE = 12f
    private const val CORNER = 2f
    private const val LABEL_LINES = 2
    private const val PNG_QUALITY = 100

    private val measurer by lazy { TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr) }

    /** The card for [choice] at [scale] pixels to a unit. */
    fun render(
        request: ShareCardRequest,
        choice: ShareCardChoice,
        scale: Float,
    ): ImageBitmap {
        val density = Density(scale)
        val quote = ExcerptCard.quote(listOf(request.quote))
        val size = ExcerptCard.quoteSize(quote.length)
        val centered = choice.template == ExcerptTemplate.Folio
        val margin = choice.template == ExcerptTemplate.Margin
        val ink = Color(choice.page.foreground)
        val accent = Color(request.accent.argb)
        val align = if (centered) TextAlign.Center else TextAlign.Start
        val contentWidth = ExcerptCard.WIDTH - 2 * PAD_LEFT
        val quoteWidth = if (margin) contentWidth - MARGIN_W - MARGIN_GAP else contentWidth
        val family: FontFamily = NovelLook.familyOf(choice.font)
        val quoteStyle =
            TextStyle(
                color = ink,
                fontFamily = family,
                fontStyle = if (margin) FontStyle.Italic else FontStyle.Normal,
                fontSize = size.sp,
                lineHeight = (size * ExcerptCard.QUOTE_LINE_HEIGHT).sp,
                textAlign = align,
            )
        val quoteLayout = measure(quote, quoteStyle, quoteWidth, scale, Int.MAX_VALUE, density)
        val footerStyle = TextStyle(fontSize = FOOTER_SIZE.sp, lineHeight = (FOOTER_SIZE * FOOTER_LINE).sp)
        val label = listOf(request.title.trim(), request.chapterLabel.trim()).filter { it.isNotEmpty() }.joinToString("  ·  ")
        val labelStyle = footerStyle.copy(color = ink.copy(alpha = MUTED), fontWeight = FontWeight.Bold, textAlign = align)
        val labelLayout = label.takeIf { it.isNotEmpty() }?.let { measure(it, labelStyle, contentWidth, scale, LABEL_LINES, density) }
        val brandStyle = footerStyle.copy(color = accent, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
        val brandLayout = measure(BRAND, brandStyle, contentWidth, scale, 1, density)
        val brandWidth = brandLayout.size.width / scale.toDouble()
        val nameRoom = (contentWidth - brandWidth - if (centered) BRAND_GAP else 0.0).coerceAtLeast(0.0)
        val nameStyle = footerStyle.copy(color = ink.copy(alpha = MUTED))
        val nameLayout = measure(ExcerptCard.readerName(choice.name), nameStyle, nameRoom, scale, 1, density, TextOverflow.Ellipsis)

        var y = PAD_TOP
        val topRule: Double?
        val bar: Double?
        when (choice.template) {
            ExcerptTemplate.Plain -> {
                bar = y
                topRule = null
                y += BAR_H + BAR_GAP
            }

            ExcerptTemplate.Folio -> {
                topRule = y
                bar = null
                y += RULE_H + RULE_GAP
            }

            ExcerptTemplate.Margin -> {
                topRule = null
                bar = null
            }
        }
        val quoteLeft = if (margin) PAD_LEFT + MARGIN_W + MARGIN_GAP else PAD_LEFT
        val quoteTop = y
        val quoteHeight = quoteLayout.size.height / scale.toDouble()
        y += quoteHeight + if (centered) BODY_GAP_CENTERED else BODY_GAP
        val ruleY = y
        y += if (centered) RULE_H else 1.0
        y += FOOTER_GAP
        val labelTop = y
        y += (labelLayout?.size?.height ?: 0) / scale.toDouble()
        y += NAME_GAP
        val footerTop = y
        val footerHeight = FOOTER_SIZE * FOOTER_LINE
        y += footerHeight + PAD_BOTTOM

        val bitmap =
            ImageBitmap(
                (ExcerptCard.WIDTH * scale).roundToInt().coerceAtLeast(1),
                ceil(y * scale).toInt().coerceAtLeast(1),
                ImageBitmapConfig.Argb8888,
            )
        val s = scale
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(bitmap), Size(bitmap.width.toFloat(), bitmap.height.toFloat())) {
            drawRect(Color(choice.page.background))
            bar?.let { drawBar(PAD_LEFT, it, BAR_W, BAR_H, s, accent) }
            if (margin) drawBar(PAD_LEFT, quoteTop, MARGIN_W, quoteHeight, s, accent)
            topRule?.let { rule((ExcerptCard.WIDTH - RULE_W) / 2, it, s, accent, ink) }
            put(quoteLayout, quoteLeft, quoteTop, s)
            if (centered) {
                rule((ExcerptCard.WIDTH - RULE_W) / 2, ruleY, s, accent, ink)
            } else {
                drawRect(
                    ink.copy(alpha = DIVIDER),
                    Offset((PAD_LEFT * s).toFloat(), (ruleY * s).toFloat()),
                    Size((contentWidth * s).toFloat(), s),
                )
            }
            labelLayout?.let { put(it, PAD_LEFT, labelTop, s) }
            val nameWidth = nameLayout.size.width / s.toDouble()
            val nameX: Double
            val brandX: Double
            if (centered) {
                val total = nameWidth + BRAND_GAP + brandWidth
                nameX = PAD_LEFT + (contentWidth - total) / 2
                brandX = nameX + nameWidth + BRAND_GAP
            } else {
                nameX = PAD_LEFT
                brandX = PAD_LEFT + contentWidth - brandWidth
            }
            put(nameLayout, nameX, footerTop, s)
            put(brandLayout, brandX, footerTop, s)
        }
        return bitmap
    }

    /** The PNG bytes of [picture]. */
    fun png(picture: ImageBitmap): ByteArray? =
        runCatching {
            Image.makeFromBitmap(picture.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG, PNG_QUALITY)?.bytes
        }.getOrNull()

    private fun measure(
        text: String,
        style: TextStyle,
        width: Double,
        scale: Float,
        maxLines: Int,
        density: Density,
        overflow: TextOverflow = TextOverflow.Ellipsis,
    ) = measurer.measure(
        AnnotatedString(text),
        style,
        overflow,
        true,
        maxLines,
        constraints = Constraints(maxWidth = (width * scale).roundToInt()),
        density = density,
    )

    private fun DrawScope.put(
        layout: TextLayoutResult,
        left: Double,
        top: Double,
        scale: Float,
    ) {
        drawText(layout, topLeft = Offset((left * scale).toFloat(), (top * scale).toFloat()))
    }

    private fun DrawScope.drawBar(
        left: Double,
        top: Double,
        width: Double,
        height: Double,
        scale: Float,
        color: Color,
    ) {
        drawRoundRect(
            color,
            Offset((left * scale).toFloat(), (top * scale).toFloat()),
            Size((width * scale).toFloat(), (height * scale).toFloat()),
            androidx.compose.ui.geometry
                .CornerRadius(CORNER * scale),
        )
    }

    // A hairline with a small diamond in the middle.
    private fun DrawScope.rule(
        left: Double,
        top: Double,
        scale: Float,
        accent: Color,
        ink: Color,
    ) {
        val midX = ((left + RULE_W / 2) * scale).toFloat()
        val midY = ((top + RULE_H / 2) * scale).toFloat()
        val line = ink.copy(alpha = RULE_INK)
        val hole = RULE_HOLE * scale
        drawLine(line, Offset((left * scale).toFloat(), midY), Offset(midX - hole, midY), strokeWidth = scale)
        drawLine(line, Offset(midX + hole, midY), Offset(((left + RULE_W) * scale).toFloat(), midY), strokeWidth = scale)
        val d = DIAMOND * scale
        val path =
            Path().apply {
                moveTo(midX, midY - d)
                lineTo(midX + d, midY)
                lineTo(midX, midY + d)
                lineTo(midX - d, midY)
                close()
            }
        drawPath(path, accent)
    }
}
