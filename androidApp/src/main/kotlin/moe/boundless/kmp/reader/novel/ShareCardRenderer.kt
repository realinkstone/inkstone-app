package moe.boundless.kmp.reader.novel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Draws the share card with `Canvas` (design 11.5). Text is laid out at [LAYOUT_SCALE] pixels to a unit, so the lines break the same
 * at the editor's preview and at the three times larger image that is shared; the canvas is then scaled to the size wanted. The
 * words, the sizes and where each part sits are decided in shared code and in [ShareCardLayout]; this only paints them.
 */
internal object ShareCardRenderer {
    /** Text is laid out at this many pixels to a card unit and the canvas scaled down, which keeps the line heights near exact. */
    private const val LAYOUT_SCALE = 4f
    private const val BRAND = "Inkstone"
    private const val BRAND_SPACING_PX = 0.4f
    private const val MUTED_ALPHA = 0.62
    private const val DIVIDER_ALPHA = 0.14
    private const val RULE_ALPHA = 0.5
    private const val FULL = 255
    private const val ALPHA_SHIFT = 24
    private const val RGB_MASK = 0x00FFFFFF
    private const val CORNER = 2f
    private const val DIAMOND = 5f
    private const val RULE_GAP = 12f

    /** A card laid out and ready to draw at any scale. */
    class Prepared internal constructor(
        val plan: CardPlan,
        internal val content: ShareCardContent,
        internal val quote: StaticLayout,
        internal val label: StaticLayout?,
        internal val name: String,
        internal val nameWidth: Float,
        internal val brandWidth: Float,
        internal val typeface: Typeface,
    )

    /** Lays the card of [content] out, with the face the editor's font names. */
    fun prepare(
        context: Context,
        content: ShareCardContent,
    ): Prepared {
        val state = content.state
        val base = NovelFontFaces.typeface(context, state.font)
        val face = if (state.template == ExcerptTemplate.Margin) Typeface.create(base, Typeface.ITALIC) else base
        val quotePaint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face
                textSize = (content.quoteSize * LAYOUT_SCALE).toFloat()
            }
        val centered = state.template == ExcerptTemplate.Folio
        val align = if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL
        val quoteLayout =
            layout(
                content.quote,
                quotePaint,
                ShareCardLayout.quoteWidth(state.template),
                ExcerptCard.QUOTE_LINE_HEIGHT * content.quoteSize,
                align,
                Int.MAX_VALUE,
            )
        val footerFace = footerPaint(bold = false)
        val labelLayout =
            content.label.takeIf { it.isNotEmpty() }?.let {
                layout(
                    it,
                    footerPaint(bold = true),
                    ShareCardLayout.contentWidth,
                    ShareCardLayout.footerHeight,
                    align,
                    ShareCardLayout.LABEL_MAX_LINES,
                )
            }
        val brand = footerPaint(bold = true, heavy = true)
        val brandWidth = brand.measureText(BRAND) / LAYOUT_SCALE
        val nameAvailable = ShareCardLayout.nameWidth(brandWidth.toDouble(), centered).toFloat()
        val name = TextUtils.ellipsize(state.readerName, footerFace, nameAvailable * LAYOUT_SCALE, TextUtils.TruncateAt.END).toString()
        val plan =
            ShareCardLayout.plan(
                state.template,
                quoteHeight = quoteLayout.height / LAYOUT_SCALE.toDouble(),
                labelHeight = (labelLayout?.height ?: 0) / LAYOUT_SCALE.toDouble(),
            )
        return Prepared(plan, content, quoteLayout, labelLayout, name, footerFace.measureText(name) / LAYOUT_SCALE, brandWidth, face)
    }

    /** The card at [scale] pixels to a unit: 360 units wide, so [scale] is the width over 360. */
    fun render(
        prepared: Prepared,
        scale: Float,
    ): Bitmap {
        val plan = prepared.plan
        val bitmap =
            Bitmap.createBitmap(
                (plan.width * scale).roundToInt().coerceAtLeast(1),
                ceil(plan.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        draw(canvas, prepared)
        return bitmap
    }

    private fun draw(
        canvas: Canvas,
        prepared: Prepared,
    ) {
        val plan = prepared.plan
        val content = prepared.content
        val state = content.state
        val ink = state.page.foreground
        val accent = content.accentArgb
        canvas.drawColor(state.page.background)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        plan.accentBar?.let { bar(canvas, fill, it, accent) }
        plan.marginBar?.let { bar(canvas, fill, it, accent) }
        plan.topRule?.let { rule(canvas, it, accent, ink) }
        text(canvas, prepared.quote, plan.quote, ink)
        plan.divider?.let { d ->
            fill.color = withAlpha(ink, DIVIDER_ALPHA)
            canvas.drawRect(d.left.toFloat(), d.top.toFloat(), d.right.toFloat(), d.bottom.toFloat(), fill)
        }
        plan.bottomRule?.let { rule(canvas, it, accent, ink) }
        val label = prepared.label
        val labelBox = plan.label
        if (label != null && labelBox != null) text(canvas, label, labelBox, ink)
        footer(canvas, prepared, ink, accent)
    }

    private fun text(
        canvas: Canvas,
        layout: StaticLayout,
        box: CardBox,
        ink: Int,
    ) {
        layout.paint.color = ink
        canvas.save()
        canvas.translate(box.left.toFloat(), box.top.toFloat())
        canvas.scale(1f / LAYOUT_SCALE, 1f / LAYOUT_SCALE)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun bar(
        canvas: Canvas,
        paint: Paint,
        box: CardBox,
        argb: Int,
    ) {
        paint.color = argb
        canvas.drawRoundRect(
            box.left.toFloat(),
            box.top.toFloat(),
            box.right.toFloat(),
            box.bottom.toFloat(),
            CORNER,
            CORNER,
            paint,
        )
    }

    // A hairline with a small diamond in the middle.
    private fun rule(
        canvas: Canvas,
        box: CardBox,
        accent: Int,
        ink: Int,
    ) {
        val midX = (box.left + box.width / 2).toFloat()
        val midY = (box.top + box.height / 2).toFloat()
        val stroke =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(ink, RULE_ALPHA)
                strokeWidth = 1f
            }
        canvas.drawLine(box.left.toFloat(), midY, midX - RULE_GAP, midY, stroke)
        canvas.drawLine(midX + RULE_GAP, midY, box.right.toFloat(), midY, stroke)
        val diamond =
            Path().apply {
                moveTo(midX, midY - DIAMOND)
                lineTo(midX + DIAMOND, midY)
                lineTo(midX, midY + DIAMOND)
                lineTo(midX - DIAMOND, midY)
                close()
            }
        canvas.drawPath(diamond, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
    }

    private fun footer(
        canvas: Canvas,
        prepared: Prepared,
        ink: Int,
        accent: Int,
    ) {
        val box = prepared.plan.footer
        val centered = prepared.plan.centered
        val muted = footerPaint(bold = false).apply { color = withAlpha(ink, MUTED_ALPHA) }
        val brand = footerPaint(bold = true, heavy = true).apply { color = accent }
        val metrics = muted.fontMetrics
        // The row is one line of 1.35 times the size; the words sit in the middle of it.
        val baseline =
            (box.top + (box.height - (metrics.descent - metrics.ascent) / LAYOUT_SCALE) / 2 - metrics.ascent / LAYOUT_SCALE)
                .toFloat()
        val nameX: Float
        val brandX: Float
        if (centered) {
            val total = prepared.nameWidth + ShareCardLayout.CENTERED_BRAND_GAP + prepared.brandWidth
            nameX = (box.left + (box.width - total) / 2).toFloat()
            brandX = nameX + prepared.nameWidth + ShareCardLayout.CENTERED_BRAND_GAP.toFloat()
        } else {
            nameX = box.left.toFloat()
            brandX = (box.right - prepared.brandWidth).toFloat()
        }
        canvas.save()
        canvas.translate(0f, baseline)
        canvas.scale(1f / LAYOUT_SCALE, 1f / LAYOUT_SCALE)
        canvas.drawText(prepared.name, nameX * LAYOUT_SCALE, 0f, muted)
        canvas.drawText(BRAND, brandX * LAYOUT_SCALE, 0f, brand)
        canvas.restore()
    }

    // A StaticLayout whose lines are [lineHeight] units tall: the multiplier is the wanted height over the font's natural one.
    private fun layout(
        text: String,
        paint: TextPaint,
        width: Double,
        lineHeight: Double,
        align: Layout.Alignment,
        maxLines: Int,
    ): StaticLayout {
        val natural = paint.fontMetrics.let { it.descent - it.ascent }
        val multiplier = (lineHeight * LAYOUT_SCALE / natural).toFloat()
        val widthPx = (width * LAYOUT_SCALE).roundToInt()
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, widthPx)
            .setAlignment(align)
            .setLineSpacing(0f, multiplier)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setEllipsizedWidth(widthPx)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()
    }

    private fun footerPaint(
        bold: Boolean,
        heavy: Boolean = false,
    ): TextPaint =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = (ShareCardLayout.FOOTER_SIZE * LAYOUT_SCALE).toFloat()
            typeface = footerFace(bold, heavy)
            if (heavy) letterSpacing = BRAND_SPACING_PX / ShareCardLayout.FOOTER_SIZE.toFloat()
        }

    private fun footerFace(
        bold: Boolean,
        heavy: Boolean,
    ): Typeface =
        when {
            !bold -> {
                Typeface.DEFAULT
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                Typeface.create(
                    Typeface.DEFAULT,
                    if (heavy) HEAVY_WEIGHT else BOLD_WEIGHT,
                    false,
                )
            }

            else -> {
                Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }

    private fun withAlpha(
        argb: Int,
        alpha: Double,
    ): Int = ((alpha * FULL).roundToInt() shl ALPHA_SHIFT) or (argb and RGB_MASK)

    private const val BOLD_WEIGHT = 700
    private const val HEAVY_WEIGHT = 800
}
