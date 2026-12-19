package moe.boundless.kmp.reader.comic

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.reader.ArrayPixelGrid
import moe.boundless.core.model.reader.BorderCrop
import moe.boundless.core.model.reader.CropInsets
import moe.boundless.core.model.reader.PageBackgroundSample

/** A small raster of a page, at most the given number of pixels on its long side, or null. Called off the main thread. */
internal typealias SmallRaster = (longSide: Int) -> Bitmap?

/**
 * The image analysis of the pages (ADR 0016): the border scan and the edge colour. The platform reads a small raster it already
 * has the bytes of, hands the pixels to the shared [BorderCrop] and [PageBackgroundSample] as a `PixelGrid`, and keeps the answer.
 * The shared code never sees a full picture. Each page is asked once; the answers wait in [crops] and [samples].
 */
internal class PageAnalyzer(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    /** The border scans. */
    val crops = CropCache()

    /** The edge colours. */
    val samples = SampleCache()

    private val inFlight = HashMap<String, Job>()

    /** Scans [page] of [chapterId] unless it has been. [done] runs on the main thread once the answer is in [crops]. */
    fun scan(
        chapterId: String,
        page: Int,
        raster: SmallRaster,
        done: () -> Unit,
    ) {
        crops.touch(chapterId)
        if (crops.has(chapterId, page)) return
        val key = "crop:$chapterId:$page"
        if (inFlight.containsKey(key)) return
        inFlight[key] =
            scope.launch {
                val insets = guarded { read(raster, BorderCrop.SCAN_LONG_SIDE)?.let(::insetsOf) }
                inFlight.remove(key)
                crops.put(chapterId, page, insets)
                done()
            }
    }

    /** Samples the edge colour of the page filed under [key] unless it has been. */
    fun sample(
        key: String,
        raster: SmallRaster,
        done: () -> Unit,
    ) {
        if (samples.has(key)) return
        val token = "sample:$key"
        if (inFlight.containsKey(token)) return
        inFlight[token] =
            scope.launch {
                val color = guarded { read(raster, SAMPLE_LONG_SIDE)?.let(::colorOf) }
                inFlight.remove(token)
                samples.put(key, color)
                done()
            }
    }

    /** Stops the scans in progress, when the reader closes. */
    fun cancel() {
        for (job in inFlight.values) job.cancel()
        inFlight.clear()
    }

    // A page the platform cannot read has a fallback one level up, so a failure is an empty answer and never an error to show.
    private suspend fun <T> guarded(work: () -> T?): T? =
        try {
            withContext(dispatcher) { work() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            null
        }

    private fun read(
        raster: SmallRaster,
        longSide: Int,
    ): Bitmap? = raster(longSide)

    private fun insetsOf(bitmap: Bitmap): CropInsets? = BorderCrop.scan(gridOf(bitmap))

    private fun colorOf(bitmap: Bitmap): Int? {
        if (bitmap.width < PageBackgroundSample.MIN_SIDE || bitmap.height < PageBackgroundSample.MIN_SIDE) return null
        val grid = Bitmap.createScaledBitmap(bitmap, PageBackgroundSample.GRID, PageBackgroundSample.GRID, true)
        return PageBackgroundSample.of(gridOf(grid))
    }

    private fun gridOf(bitmap: Bitmap): ArrayPixelGrid {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return ArrayPixelGrid(bitmap.width, bitmap.height, pixels)
    }

    private companion object {
        const val SAMPLE_LONG_SIDE = 192
    }
}
