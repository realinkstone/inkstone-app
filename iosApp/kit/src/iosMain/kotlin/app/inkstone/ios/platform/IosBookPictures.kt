package app.inkstone.ios.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.model.export.ImageKind
import moe.boundless.data.downloads.export.EpubImageTranscoder
import moe.boundless.data.downloads.export.TranscodedImage
import moe.boundless.data.local.PdfRasterizer
import okio.Path
import platform.CoreFoundation.CFRelease
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGPDFDocumentCreateWithURL
import platform.CoreGraphics.CGPDFDocumentIsUnlocked
import platform.CoreGraphics.CGPDFDocumentRelease
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithURL
import platform.PDFKit.PDFDocument
import platform.PDFKit.PDFPage
import platform.PDFKit.kPDFDisplayBoxMediaBox
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Re-encodes a page an e-reader or a PDF may not take (WebP, AVIF, HEIC, a bitmap) without losing anything it had, through ImageIO: a
 * lossless source ([lossless]) or a picture with transparency becomes a PNG, anything else a JPEG at full quality. For a PDF ([opaque])
 * transparency is laid on white and the result has no alpha channel. The size is read before the pixels are decoded, so a hostile
 * picture is refused first.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosEpubImageTranscoder : EpubImageTranscoder {
    override fun transcode(
        source: Path,
        target: Path,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? =
        try {
            autoreleasepool { run(source.toString(), target.toString(), opaque, lossless) }
        } catch (
            @Suppress("TooGenericExceptionCaught") _: Exception,
        ) {
            null
        }

    private fun run(
        source: String,
        target: String,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? {
        val url = IosPictures.fileUrl(source) ?: return null
        val reader = CGImageSourceCreateWithURL(url, null)
        CFRelease(url)
        if (reader == null) return null
        val image = CGImageSourceCreateImageAtIndex(reader, 0uL, null)
        CFRelease(reader)
        if (image == null) return null
        try {
            val width = CGImageGetWidth(image).toLong()
            val height = CGImageGetHeight(image).toLong()
            if (width <= 0 || height <= 0 || width * height > MAX_PIXELS) return null
            val alpha = IosPictures.hasAlpha(image)
            val png = lossless || (alpha && !opaque)
            val flat = if (alpha && opaque) IosPictures.onWhite(image, width.toInt(), height.toInt()) ?: return null else null
            try {
                val written = IosPictures.write(flat ?: image, target, if (png) IosPictures.PNG else IosPictures.JPEG)
                if (!written) return null
            } finally {
                flat?.let { CGImageRelease(it) }
            }
            return TranscodedImage(if (png) ImageKind.Png else ImageKind.Jpeg, width.toInt(), height.toInt())
        } finally {
            CGImageRelease(image)
        }
    }

    private companion object {
        const val MAX_PIXELS = 50_000_000L
    }
}

/**
 * [PdfRasterizer] over PDFKit, one document at a time. A run of pages is drawn from one open document in batches (a large PDF is parsed
 * again each time it is opened), and a page is drawn within a pixel budget so a huge page cannot use up the memory. A document is first
 * opened with CoreGraphics, which answers nothing for a damaged or locked file instead of failing.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosPdfRasterizer : PdfRasterizer {
    private val lock = Mutex()

    override suspend fun pageCount(file: Path): Int? =
        withContext(Dispatchers.IO) {
            lock.withLock { autoreleasepool { open(file)?.pageCount?.toInt() } }
        }

    override suspend fun renderPage(
        file: Path,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                autoreleasepool {
                    val document = open(file) ?: return@autoreleasepool null
                    draw(document, pageNumber, maxDimension)
                }
            }
        }

    override suspend fun renderPages(
        file: Path,
        first: Int,
        last: Int,
        maxDimension: Int,
        accept: suspend (page: Int, jpeg: ByteArray?) -> Boolean,
    ) {
        var next = first
        while (next <= last) {
            val batchEnd = minOf(last, next + BATCH - 1)
            val from = next
            // The lock is held for one batch only, so a cover or a page count for another file never waits for a whole book.
            val drawn =
                withContext(Dispatchers.IO) {
                    lock.withLock {
                        val document = autoreleasepool { open(file) }
                        (from..batchEnd).map { number ->
                            number to document?.let { autoreleasepool { draw(it, number, maxDimension) } }
                        }
                    }
                }
            for ((number, jpeg) in drawn) {
                if (!accept(number, jpeg)) return
            }
            next = batchEnd + 1
        }
    }

    override fun freeBytes(file: Path): Long? {
        val folder = file.parent?.toString() ?: return null
        val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(folder, null) ?: return null
        return (attributes[NSFileSystemFreeSize] as? NSNumber)?.longLongValue
    }

    // The document at [file], or null when it is damaged or locked by a password.
    private fun open(file: Path): PDFDocument? {
        val path = file.toString()
        val url = IosPictures.fileUrl(path) ?: return null
        val probe = CGPDFDocumentCreateWithURL(url)
        CFRelease(url)
        if (probe == null) return null
        val unlocked = CGPDFDocumentIsUnlocked(probe)
        CGPDFDocumentRelease(probe)
        if (!unlocked) return null
        val document = PDFDocument(uRL = NSURL.fileURLWithPath(path))
        return if (document.isLocked) null else document
    }

    private fun draw(
        document: PDFDocument,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray? {
        if (pageNumber < 1 || pageNumber.toULong() > document.pageCount) return null
        val page: PDFPage = document.pageAtIndex((pageNumber - 1).toULong()) ?: return null
        val (boxWidth, boxHeight) = page.boundsForBox(kPDFDisplayBoxMediaBox).useContents { size.width to size.height }
        // A page turned a quarter is drawn with its sides swapped, as it is shown.
        val turned = (page.rotation % HALF_TURN + HALF_TURN) % HALF_TURN == QUARTER_TURN
        val pageWidth = if (turned) boxHeight else boxWidth
        val pageHeight = if (turned) boxWidth else boxHeight
        if (pageWidth <= 0.0 || pageHeight <= 0.0) return null
        var scale = maxDimension / max(pageWidth, pageHeight)
        // A page far wider or taller than usual is drawn smaller, not at a size that would not fit in memory.
        val pixels = pageWidth * scale * pageHeight * scale
        if (pixels > MAX_PIXELS) scale *= sqrt(MAX_PIXELS / pixels)
        val width = (pageWidth * scale).toInt().coerceAtLeast(1)
        val height = (pageHeight * scale).toInt().coerceAtLeast(1)
        val context = IosPictures.whiteContext(width, height) ?: return null
        try {
            CGContextScaleCTM(context, width / pageWidth, height / pageHeight)
            page.drawWithBox(kPDFDisplayBoxMediaBox, toContext = context)
            val image = CGBitmapContextCreateImage(context) ?: return null
            return try {
                IosPictures.jpegBytes(image, JPEG_QUALITY)
            } finally {
                CGImageRelease(image)
            }
        } finally {
            CGContextRelease(context)
        }
    }

    private companion object {
        const val JPEG_QUALITY = 0.86
        const val BATCH = 16
        const val MAX_PIXELS = 6_000_000.0
        const val HALF_TURN = 180L
        const val QUARTER_TURN = 90L
    }
}
