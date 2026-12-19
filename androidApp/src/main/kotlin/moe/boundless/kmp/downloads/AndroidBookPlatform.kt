package moe.boundless.kmp.downloads

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.LeadingMarginSpan
import androidx.core.content.res.ResourcesCompat
import moe.boundless.data.downloads.export.BookAlign
import moe.boundless.data.downloads.export.BookDocumentInfo
import moe.boundless.data.downloads.export.BookFont
import moe.boundless.data.downloads.export.BookImageSize
import moe.boundless.data.downloads.export.BookPageSink
import moe.boundless.data.downloads.export.BookPlatform
import moe.boundless.data.downloads.export.BookTextBlock
import moe.boundless.data.downloads.export.BookTextStyle
import moe.boundless.data.downloads.export.BookTypesetter
import moe.boundless.kmp.R
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What a novel exported as a PDF book asks of Android: `StaticLayout` sets the type (the high quality line breaker, the system's
 * hyphenation, justification, joined and right to left scripts) in Literata, the book face the reader has, and `PdfDocument` takes the
 * pages. The page layout itself is the shared Kotlin one.
 */
internal class AndroidBookPlatform(
    private val context: Context,
) : BookPlatform {
    override fun typesetter(language: String): BookTypesetter = AndroidBookTypesetter(context, language)

    override fun openDocument(
        target: String,
        info: BookDocumentInfo,
    ): BookPageSink = AndroidBookSink(File(target))
}

internal class AndroidBookBlock(
    val layout: StaticLayout,
) : BookTextBlock {
    override val lineCount: Int get() = layout.lineCount

    override fun lineBottom(index: Int): Double = layout.getLineBottom(index).toDouble()

    override fun lineWidth(index: Int): Double = layout.getLineWidth(index).toDouble()
}

internal class AndroidBookTypesetter(
    context: Context,
    language: String,
) : BookTypesetter {
    private val locale: Locale = Locale.forLanguageTag(language.takeIf { it != "und" && it.isNotBlank() } ?: "")
    private val book: Typeface = ResourcesCompat.getFont(context, R.font.novel_literata) ?: Typeface.SERIF
    private val faces = HashMap<BookFont, Typeface>()

    private fun face(font: BookFont): Typeface =
        faces.getOrPut(font) {
            when (font) {
                BookFont.BodyItalic -> Typeface.create(book, Typeface.ITALIC)
                BookFont.Heading -> Typeface.create(book, Typeface.BOLD)
                else -> book
            }
        }

    override fun layout(
        text: String,
        style: BookTextStyle,
        width: Double,
    ): BookTextBlock {
        val paint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = face(style.font)
                textSize = style.size.toFloat()
                color = shade(style.gray)
                letterSpacing = style.tracking.toFloat()
                textLocale = locale
            }
        val metrics = paint.fontMetrics
        val natural = metrics.descent - metrics.ascent
        val source: CharSequence =
            if (style.firstLineIndent > 0) {
                // The indent is the start of the first line: the left in a book read from the left, the right in one read from the right.
                SpannableString(text).apply {
                    setSpan(LeadingMarginSpan.Standard(style.firstLineIndent.roundToInt(), 0), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                }
            } else {
                text
            }
        val layout =
            StaticLayout.Builder
                .obtain(source, 0, source.length, paint, max(1, width.toInt()))
                .setAlignment(
                    when (style.align) {
                        BookAlign.Center -> Layout.Alignment.ALIGN_CENTER
                        BookAlign.End -> Layout.Alignment.ALIGN_OPPOSITE
                        else -> Layout.Alignment.ALIGN_NORMAL
                    },
                ).setLineSpacing((style.leading - natural).toFloat(), 1f)
                .setIncludePad(false)
                .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
                .setJustificationMode(
                    if (style.align ==
                        BookAlign.Justify
                    ) {
                        LineBreaker.JUSTIFICATION_MODE_INTER_WORD
                    } else {
                        LineBreaker.JUSTIFICATION_MODE_NONE
                    },
                ).setTextDirection(if (style.rightToLeft) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .build()
        return AndroidBookBlock(layout)
    }

    override fun imageSize(path: String): BookImageSize? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) BookImageSize(bounds.outWidth, bounds.outHeight) else null
    }
}

/** A PDF being written a page at a time; nothing reaches the file until [finish]. */
internal class AndroidBookSink(
    private val file: File,
) : BookPageSink {
    private val document = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var count = 0

    override fun beginPage(
        width: Double,
        height: Double,
    ) {
        page = document.startPage(PdfDocument.PageInfo.Builder(width.roundToInt(), height.roundToInt(), ++count).create())
    }

    override fun drawText(
        block: BookTextBlock,
        firstLine: Int,
        endLine: Int,
        x: Double,
        top: Double,
    ) {
        val canvas = page?.canvas ?: return
        val layout = (block as AndroidBookBlock).layout
        if (firstLine >= endLine || endLine > layout.lineCount) return
        val from = layout.getLineTop(firstLine)
        val to = layout.getLineBottom(endLine - 1)
        canvas.save()
        canvas.translate(x.toFloat(), (top - from).toFloat())
        canvas.clipRect(0f, from.toFloat(), layout.width.toFloat(), to.toFloat())
        layout.draw(canvas)
        canvas.restore()
    }

    override fun drawLine(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        thickness: Double,
        gray: Double,
        dotted: Boolean,
    ) {
        val canvas = page?.canvas ?: return
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = thickness.toFloat()
                color = shade(gray)
                if (dotted) {
                    strokeCap = Paint.Cap.ROUND
                    pathEffect = DashPathEffect(floatArrayOf(0.01f, (thickness * DOT_GAP).toFloat()), 0f)
                }
            }
        canvas.drawLine(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), paint)
    }

    override fun drawImage(
        path: String,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
    ): Boolean {
        val canvas = page?.canvas ?: return false
        val bitmap = decode(path) ?: return false
        try {
            canvas.drawBitmap(
                bitmap,
                null,
                RectF(x.toFloat(), y.toFloat(), (x + width).toFloat(), (y + height).toFloat()),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
        } finally {
            bitmap.recycle()
        }
        return true
    }

    override fun endPage() {
        page?.let { document.finishPage(it) }
        page = null
    }

    override fun finish() {
        endPage()
        try {
            file.outputStream().use { document.writeTo(it) }
        } finally {
            document.close()
        }
    }

    override fun cancel() {
        try {
            page?.let { document.finishPage(it) }
        } catch (_: IllegalStateException) {
            // A page that was never started.
        }
        document.close()
        file.delete()
    }

    // The cover at its own size, down only as far as a phone can hold.
    private fun decode(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > MAX_COVER_SIDE || bounds.outHeight / sample > MAX_COVER_SIDE) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val DOT_GAP = 3.2
        const val MAX_COVER_SIDE = 4096
    }
}

private fun shade(gray: Double): Int {
    val level = (gray * 255).roundToInt().coerceIn(0, 255)
    return Color.rgb(level, level, level)
}
