package moe.boundless.desktop.reader

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Font
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.nio.file.Files
import java.nio.file.Path

/** Pictures made in memory for the reader's tests: a page of a given size with bands of colour and its number, as a PNG or a JPEG. */
internal object ReaderFixtures {
    private val COLOURS =
        intArrayOf(0xFF3F6FE0.toInt(), 0xFFE0563F.toInt(), 0xFF3FE08A.toInt(), 0xFFE0C03F.toInt(), 0xFF9B3FE0.toInt(), 0xFF3FD0E0.toInt())

    /** A page [width] by [height] pixels: [number] picks its colour and is written large in it, with a darker band every 400 rows. */
    fun page(
        width: Int,
        height: Int,
        number: Int,
        format: EncodedImageFormat = EncodedImageFormat.PNG,
    ): ByteArray {
        val surface = Surface.makeRasterN32Premul(width, height)
        val canvas = surface.canvas
        canvas.clear(COLOURS[number % COLOURS.size])
        val band = Paint().apply { color = 0x33000000 }
        var y = 0
        while (y < height) {
            canvas.drawRect(Rect.makeXYWH(0f, y.toFloat(), width.toFloat(), 40f), band)
            y += 400
        }
        label(canvas, "${number + 1}", width, height)
        return surface.makeImageSnapshot().encodeToData(format, QUALITY)!!.bytes
    }

    private fun label(
        canvas: Canvas,
        text: String,
        width: Int,
        height: Int,
    ) {
        val font = Font(null, width / 4f)
        val paint = Paint().apply { color = 0xFFFFFFFF.toInt() }
        canvas.drawString(text, width / 2f - width / 8f, minOf(height / 2f, width.toFloat()), font, paint)
    }

    /** Writes [count] pages of [width] by [height] pixels into [folder] and returns the `file://` addresses the reader is given. */
    fun files(
        folder: Path,
        count: Int,
        width: Int = 800,
        height: Int = 1200,
    ): List<String> =
        (0 until count).map { number ->
            val file = folder.resolve("page-$number.png")
            Files.write(file, page(width, height, number))
            "file://$file"
        }

    private const val QUALITY = 90
}
