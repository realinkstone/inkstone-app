package moe.boundless.desktop.platform

import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/** Reads a picture from the clipboard, as the bytes of an image file. A test puts a fake in its place. */
internal fun interface PictureClipboard {
    /** The bytes of the picture on the clipboard, or null when it holds none (or the system would not give it). Blocking. */
    fun read(): ByteArray?
}

/**
 * The clipboard of the desktop session. A copied picture file (Copy in Explorer) answers with the file as it is, so a WebP stays a
 * WebP; a picture copied from a program answers as a PNG. A session without a clipboard (a headless run) answers null and never throws.
 */
internal object SystemPictureClipboard : PictureClipboard {
    /** The largest picture file taken from the clipboard. */
    const val MAX_FILE_BYTES: Long = 40L * 1024 * 1024

    override fun read(): ByteArray? = runCatching { fromBoard() }.getOrNull()

    private fun fromBoard(): ByteArray? {
        val board = Toolkit.getDefaultToolkit().systemClipboard
        if (board.isDataFlavorAvailable(DataFlavor.javaFileListFlavor)) {
            val files = (board.getData(DataFlavor.javaFileListFlavor) as? List<*>).orEmpty().filterIsInstance<File>()
            val picture = files.firstOrNull { it.isFile && it.length() in 1..MAX_FILE_BYTES }
            if (picture != null) return picture.readBytes()
        }
        if (board.isDataFlavorAvailable(DataFlavor.imageFlavor)) {
            return (board.getData(DataFlavor.imageFlavor) as? Image)?.let(::pngOf)
        }
        return null
    }

    private fun pngOf(image: Image): ByteArray? {
        val width = image.getWidth(null)
        val height = image.getHeight(null)
        if (width <= 0 || height <= 0) return null
        val buffered =
            image as? BufferedImage ?: BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { copy ->
                val pen = copy.createGraphics()
                try {
                    pen.drawImage(image, 0, 0, null)
                } finally {
                    pen.dispose()
                }
            }
        val out = ByteArrayOutputStream()
        return if (ImageIO.write(buffered, "png", out)) out.toByteArray() else null
    }
}
