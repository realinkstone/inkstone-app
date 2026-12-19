package moe.boundless.desktop.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.data.local.PdfRasterizer
import okio.Path
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max

/**
 * [PdfRasterizer] over Apache PDFBox: the pages of a PDF are counted and drawn on a white ground, one page at a time, because the
 * renderer holds a font cache that is not safe to share. A damaged file or one protected by a password answers null, which the importer
 * words as "could not be opened". A page is drawn at the size it will be shown, so a large poster is never rasterized whole.
 */
internal class PdfBoxRasterizer : PdfRasterizer {
    private val lock = Mutex()

    override suspend fun pageCount(file: Path): Int? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                try {
                    Loader.loadPDF(file.toFile()).use { it.numberOfPages }
                } catch (e: IOException) {
                    null
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: RuntimeException,
                ) {
                    null
                }
            }
        }

    override suspend fun renderPage(
        file: Path,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                try {
                    Loader.loadPDF(file.toFile()).use { document ->
                        if (pageNumber < 1 || pageNumber > document.numberOfPages) return@use null
                        val box = document.getPage(pageNumber - 1).cropBox
                        val longest = max(box.width, box.height).coerceAtLeast(1f)
                        val scale = (maxDimension / longest).coerceIn(MIN_SCALE, MAX_SCALE)
                        val picture = PDFRenderer(document).renderImage(pageNumber - 1, scale, ImageType.RGB)
                        jpeg(picture)
                    }
                } catch (e: IOException) {
                    null
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: RuntimeException,
                ) {
                    null
                } catch (e: OutOfMemoryError) {
                    null
                }
            }
        }

    private fun jpeg(picture: BufferedImage): ByteArray? {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").asSequence().firstOrNull() ?: return null
        val out = ByteArrayOutputStream()
        try {
            val params = writer.defaultWriteParam
            params.compressionMode = ImageWriteParam.MODE_EXPLICIT
            params.compressionQuality = JPEG_QUALITY
            ImageIO.createImageOutputStream(out).use { stream ->
                writer.output = stream
                writer.write(null, IIOImage(picture, null, null), params)
            }
        } finally {
            writer.dispose()
        }
        return out.toByteArray()
    }

    private companion object {
        const val JPEG_QUALITY = 0.88f
        const val MIN_SCALE = 0.05f
        const val MAX_SCALE = 8f
    }
}
