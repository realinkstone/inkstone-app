package moe.boundless.data.downloads.export

import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.font.LineBreakMeasurer
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import java.text.AttributedString
import javax.imageio.ImageIO

/** A line of a block laid out with Java2D: the text of it and how wide it came to. */
internal class AwtLine(
    val text: String,
    val width: Double,
    val first: Boolean,
    val last: Boolean,
)

internal class AwtBlock(
    val style: BookTextStyle,
    val width: Double,
    val lines: List<AwtLine>,
) : BookTextBlock {
    override val lineCount: Int get() = lines.size

    override fun lineBottom(index: Int): Double = style.leading * (index + 1)

    override fun lineWidth(index: Int): Double = lines[index].width
}

/** Sets text with the metrics of a real font so the pages a test makes can be looked at. */
internal class AwtTypesetter(
    private val images: Map<String, BookImageSize> = emptyMap(),
) : BookTypesetter {
    private val context = FontRenderContext(AffineTransform(), true, true)

    fun fontFor(style: BookTextStyle): Font {
        val face =
            when (style.font) {
                BookFont.Heading -> Font("Serif", Font.BOLD, 1)
                BookFont.BodyItalic -> Font("Serif", Font.ITALIC, 1)
                else -> Font("Serif", Font.PLAIN, 1)
            }
        return face.deriveFont(style.size.toFloat())
    }

    override fun layout(
        text: String,
        style: BookTextStyle,
        width: Double,
    ): BookTextBlock {
        if (text.isBlank()) return AwtBlock(style, width, emptyList())
        val font = fontFor(style)
        val attributed = AttributedString(text)
        attributed.addAttribute(java.awt.font.TextAttribute.FONT, font)
        val measurer = LineBreakMeasurer(attributed.iterator, context)
        val lines = ArrayList<AwtLine>()
        var first = true
        while (measurer.position < text.length) {
            val room = if (first) width - style.firstLineIndent else width
            var end = measurer.nextOffset(room.toFloat())
            if (end <= measurer.position) end = measurer.position + 1
            val start = measurer.position
            val layout = measurer.nextLayout(room.toFloat(), end, false)
            val piece = text.substring(start, measurer.position).trimEnd()
            lines += AwtLine(piece, layout.advance.toDouble(), first, measurer.position >= text.length)
            first = false
        }
        return AwtBlock(style, width, lines)
    }

    override fun imageSize(path: String): BookImageSize? = images[path]
}

/** One thing drawn on a page. */
internal sealed interface Drawn {
    data class Text(
        val block: AwtBlock,
        val firstLine: Int,
        val endLine: Int,
        val x: Double,
        val top: Double,
    ) : Drawn {
        val lines: List<String> get() = block.lines.subList(firstLine, endLine).map { it.text }
    }

    data class Rule(
        val x1: Double,
        val y1: Double,
        val x2: Double,
        val y2: Double,
        val dotted: Boolean,
    ) : Drawn

    data class Picture(
        val path: String,
        val x: Double,
        val y: Double,
        val width: Double,
        val height: Double,
    ) : Drawn
}

internal class DrawnPage(
    val width: Double,
    val height: Double,
) {
    val things = ArrayList<Drawn>()

    val texts: List<Drawn.Text> get() = things.filterIsInstance<Drawn.Text>()
}

/** A document that keeps what is drawn on it, and can paint the pages as pictures. */
internal open class RecordingSink(
    private val typesetter: AwtTypesetter,
) : BookPageSink {
    val pages = ArrayList<DrawnPage>()
    var finished = false
    var cancelled = false

    /** How many pages were drawn. */
    fun recordedPages(): Int = pages.size

    override fun beginPage(
        width: Double,
        height: Double,
    ) {
        pages += DrawnPage(width, height)
    }

    override fun drawText(
        block: BookTextBlock,
        firstLine: Int,
        endLine: Int,
        x: Double,
        top: Double,
    ) {
        pages.last().things += Drawn.Text(block as AwtBlock, firstLine, endLine, x, top)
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
        pages.last().things += Drawn.Rule(x1, y1, x2, y2, dotted)
    }

    override fun drawImage(
        path: String,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
    ): Boolean {
        pages.last().things += Drawn.Picture(path, x, y, width, height)
        return true
    }

    override fun endPage() = Unit

    override fun finish() {
        finished = true
    }

    override fun cancel() {
        cancelled = true
    }

    /** Paints page [index] at twice its size. */
    fun render(index: Int): BufferedImage {
        val page = pages[index]
        val scale = 2.0
        val image = BufferedImage((page.width * scale).toInt(), (page.height * scale).toInt(), BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
        g.color = Color(0xFB, 0xF8, 0xF2)
        g.fillRect(0, 0, image.width, image.height)
        g.scale(scale, scale)
        for (thing in page.things) {
            when (thing) {
                is Drawn.Text -> {
                    paintText(g, thing)
                }

                is Drawn.Rule -> {
                    g.color = Color(140, 140, 140)
                    if (thing.dotted) {
                        g.stroke =
                            java.awt.BasicStroke(
                                0.9f,
                                java.awt.BasicStroke.CAP_ROUND,
                                java.awt.BasicStroke.JOIN_ROUND,
                                1f,
                                floatArrayOf(0.1f, 3f),
                                0f,
                            )
                    } else {
                        g.stroke = java.awt.BasicStroke(0.6f)
                    }
                    g.draw(
                        java.awt.geom.Line2D
                            .Double(thing.x1, thing.y1, thing.x2, thing.y2),
                    )
                }

                is Drawn.Picture -> {
                    g.color = Color(70, 80, 110)
                    g.fill(
                        java.awt.geom.Rectangle2D
                            .Double(thing.x, thing.y, thing.width, thing.height),
                    )
                    g.color = Color.WHITE
                    g.drawString("cover", (thing.x + thing.width / 2 - 14).toFloat(), (thing.y + thing.height / 2).toFloat())
                }
            }
        }
        g.dispose()
        return image
    }

    private fun paintText(
        g: java.awt.Graphics2D,
        text: Drawn.Text,
    ) {
        val style = text.block.style
        g.font = typesetter.fontFor(style)
        val shade = (style.gray * 255).toInt().coerceIn(0, 255)
        g.color = Color(shade, shade, shade)
        val metrics = g.fontMetrics
        val rtl = style.rightToLeft
        for (i in text.firstLine until text.endLine) {
            val line = text.block.lines[i]
            val top =
                text.top + (if (i == 0) 0.0 else text.block.lineBottom(i - 1)) -
                    (if (text.firstLine == 0) 0.0 else text.block.lineBottom(text.firstLine - 1))
            val baseline = top + (style.leading - (metrics.ascent + metrics.descent)) / 2 + metrics.ascent
            val indent = if (line.first) style.firstLineIndent else 0.0
            val room = text.block.width - indent
            val spaces = line.text.count { it == ' ' }
            if (style.align == BookAlign.Justify && !line.last && spaces > 0) {
                val extra = (room - line.width) / spaces
                var cursor = if (rtl) text.x + text.block.width - indent else text.x + indent
                for (word in line.text.split(' ')) {
                    val w = metrics.stringWidth(word).toDouble()
                    g.drawString(word, (if (rtl) cursor - w else cursor).toFloat(), baseline.toFloat())
                    val step = w + metrics.stringWidth(" ") + extra
                    cursor += if (rtl) -step else step
                }
            } else {
                val offset =
                    when (style.align) {
                        BookAlign.Center -> (room - line.width) / 2 + indent
                        BookAlign.End -> if (rtl) indent else room - line.width + indent
                        else -> if (rtl) room - line.width else indent
                    }
                val x = if (rtl && style.align != BookAlign.Center) text.x + offset else text.x + offset
                g.drawString(line.text, x.toFloat(), baseline.toFloat())
            }
        }
    }

    /** Writes every page as `page-NNN.png` in [directory]. */
    fun save(directory: File) {
        directory.mkdirs()
        for (i in pages.indices) ImageIO.write(render(i), "png", File(directory, "page-${(i + 1).toString().padStart(3, '0')}.png"))
    }
}
