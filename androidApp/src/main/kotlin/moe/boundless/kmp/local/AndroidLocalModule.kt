package moe.boundless.kmp.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.data.local.GuardedPdfRasterizer
import moe.boundless.data.local.LocalFilesRoot
import moe.boundless.data.local.PdfRasterizer
import moe.boundless.data.local.RarExtractor
import moe.boundless.data.local.folders.FolderBackend
import okio.Path
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/** Where imported files live and how a PDF is drawn on Android: below the app's files, and by the platform's own PDF renderer. */
internal val androidLocalModule =
    module {
        single { LocalFilesRoot((androidContext().filesDir.absolutePath + "/local_imports").toPath()) }
        single<PdfRasterizer> {
            GuardedPdfRasterizer(AndroidPdfRasterizer(), (androidContext().filesDir.absolutePath + "/pdf_guard").toPath(), get())
        }
        single<RarExtractor> { LibarchiveRarExtractor() }
        single<FolderBackend> { SafFolderBackend(androidContext()) }
    }

/**
 * [PdfRasterizer] over `android.graphics.pdf.PdfRenderer`, one page at a time since the renderer is not thread safe. A run of pages is
 * drawn from one open file in batches (a large PDF is parsed again each time it is opened), and a page is drawn within a pixel budget
 * so a huge page cannot exhaust memory. An out of memory error on one page leaves that page out, as any other failure does.
 */
internal class AndroidPdfRasterizer : PdfRasterizer {
    private val lock = Mutex()

    override suspend fun pageCount(file: Path): Int? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                try {
                    ParcelFileDescriptor.open(File(file.toString()), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        PdfRenderer(fd).use { it.pageCount }
                    }
                } catch (_: Exception) {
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
                    ParcelFileDescriptor.open(File(file.toString()), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                        PdfRenderer(fd).use { renderer -> drawPage(renderer, pageNumber, maxDimension) }
                    }
                } catch (_: Exception) {
                    null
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
            var stopped = false
            // The lock is held for one batch only, so a cover or a page count for another file is never kept waiting for a whole book.
            val drawn =
                withContext(Dispatchers.IO) {
                    lock.withLock {
                        val pages = ArrayList<Pair<Int, ByteArray?>>(batchEnd - next + 1)
                        try {
                            ParcelFileDescriptor.open(File(file.toString()), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                                PdfRenderer(fd).use { renderer ->
                                    for (number in next..batchEnd) pages += number to drawPage(renderer, number, maxDimension)
                                }
                            }
                        } catch (_: Exception) {
                            // The pages drawn before the failure are kept; the rest of the batch come back as failed.
                            for (number in (pages.size + next)..batchEnd) pages += number to null
                        }
                        pages
                    }
                }
            for ((number, jpeg) in drawn) {
                if (!accept(number, jpeg)) {
                    stopped = true
                    break
                }
            }
            if (stopped) return
            next = batchEnd + 1
        }
    }

    override fun freeBytes(file: Path): Long? = File(file.toString()).parentFile?.usableSpace

    private fun drawPage(
        renderer: PdfRenderer,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray? {
        if (pageNumber < 1 || pageNumber > renderer.pageCount) return null
        return try {
            renderer.openPage(pageNumber - 1).use { page ->
                var scale = maxDimension.toFloat() / max(page.width, page.height).coerceAtLeast(1)
                // A page far wider or taller than usual is drawn smaller, not at the size that would not fit in memory.
                val pixels = page.width.toDouble() * scale * page.height * scale
                if (pixels > MAX_PIXELS) scale *= kotlin.math.sqrt(MAX_PIXELS / pixels).toFloat()
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    ByteArrayOutputStream()
                        .also { out ->
                            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                        }.toByteArray()
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private companion object {
        const val JPEG_QUALITY = 86
        const val BATCH = 16
        const val MAX_PIXELS = 6_000_000.0
    }
}
