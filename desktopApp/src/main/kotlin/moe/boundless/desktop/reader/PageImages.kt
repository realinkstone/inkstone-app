package moe.boundless.desktop.reader

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** The page actions that take the picture of a page out of the reader: keep it as a file, put it on the clipboard, or open it. */
internal object PageImages {
    /** The extension the bytes of a picture are best kept with, from its first bytes; PNG for a format no viewer is sure to know. */
    fun extensionOf(bytes: ByteArray): String =
        when {
            bytes.startsWith(0x89, 0x50, 0x4E, 0x47) -> "png"

            bytes.startsWith(0xFF, 0xD8, 0xFF) -> "jpg"

            bytes.startsWith(0x47, 0x49, 0x46, 0x38) -> "gif"

            bytes.size > WEBP_HEADER && bytes.startsWith(0x52, 0x49, 0x46, 0x46) &&
                String(bytes, WEBP_AT, WEBP_LENGTH, Charsets.US_ASCII) == "WEBP" -> "webp"

            else -> "png"
        }

    /** The bytes to keep: the picture as it came when a viewer knows the format, else the same picture as a PNG. */
    fun portable(bytes: ByteArray): ByteArray {
        val known =
            bytes.startsWith(0x89, 0x50, 0x4E, 0x47) || bytes.startsWith(0xFF, 0xD8, 0xFF) || bytes.startsWith(0x47, 0x49, 0x46, 0x38)
        if (known) return bytes
        return runCatching { Image.makeFromEncoded(bytes).encodeToData(EncodedImageFormat.PNG)?.bytes }.getOrNull() ?: bytes
    }

    /** A file name for page [page] of a chapter that is safe on Windows. */
    fun fileName(
        title: String,
        chapter: String,
        page: Int,
        extension: String,
    ): String {
        val base = "$title - $chapter - ${page.toString().padStart(PAGE_DIGITS, '0')}"
        return base
            .replace(UNSAFE, " ")
            .replace(SPACES, " ")
            .trim()
            .take(MAX_NAME) + "." + extension
    }

    /** Asks where to keep the picture and writes it there. The path it was kept at, or null when the reader cancelled or the write failed. */
    fun saveAs(
        parent: Frame?,
        bytes: ByteArray,
        suggested: String,
    ): Path? {
        val dialog = FileDialog(parent, "Save image", FileDialog.SAVE)
        dialog.file = suggested
        dialog.isVisible = true
        val name = dialog.file ?: return null
        val target = Path.of(dialog.directory ?: return null, name)
        return try {
            Files.write(target, portable(bytes))
            target
        } catch (e: IOException) {
            null
        }
    }

    /** Puts the picture on the clipboard. False when it cannot be decoded or the system would not take it. */
    fun copy(bytes: ByteArray): Boolean =
        runCatching {
            val picture = Image.makeFromEncoded(bytes).toComposeImageBitmap().toAwtImage()
            Toolkit.getDefaultToolkit().systemClipboard.setContents(PictureSelection(picture), null)
        }.isSuccess

    /** Writes the picture to the temporary folder and hands it to the viewer the system has for it. */
    fun open(
        folder: Path,
        bytes: ByteArray,
        name: String,
    ): Boolean =
        runCatching {
            Files.createDirectories(folder)
            val file = folder.resolve(name)
            Files.write(file, portable(bytes))
            Desktop.getDesktop().open(file.toFile())
        }.isSuccess

    private fun ByteArray.startsWith(vararg head: Int): Boolean =
        size >= head.size && head.indices.all { (this[it].toInt() and BYTE_MASK) == head[it] }

    private class PictureSelection(
        private val picture: java.awt.Image,
    ) : Transferable {
        override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)

        override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = flavor == DataFlavor.imageFlavor

        override fun getTransferData(flavor: DataFlavor): Any {
            if (flavor != DataFlavor.imageFlavor) throw UnsupportedFlavorException(flavor)
            return picture
        }
    }

    // What Windows will not have in a file name, and the runs of blanks that leaves behind.
    private val UNSAFE = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val SPACES = Regex("\\s+")

    private const val BYTE_MASK = 0xFF
    private const val WEBP_HEADER = 12
    private const val WEBP_AT = 8
    private const val WEBP_LENGTH = 4
    private const val PAGE_DIGITS = 3
    private const val MAX_NAME = 120
}
