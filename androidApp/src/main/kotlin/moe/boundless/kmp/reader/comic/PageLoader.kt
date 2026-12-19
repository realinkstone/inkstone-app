package moe.boundless.kmp.reader.comic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import coil3.BitmapImage
import coil3.Image
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.memory.MemoryCache
import coil3.network.NetworkClient
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Dimension
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.reader.PageDecodePlan
import moe.boundless.core.model.reader.PageDecoding
import moe.boundless.core.model.reader.ReaderBudgets
import moe.boundless.kmp.ui.images.diskCacheKey
import moe.boundless.kmp.ui.images.fetchDescrambled
import moe.boundless.kmp.ui.images.memoryCacheKey
import java.io.IOException

/** What loading a page produced. */
internal sealed interface PageLoad {
    /** The picture decoded whole. [width] and [height] are the picture's own pixels, not the decoded size. */
    class Whole(
        val bitmap: Bitmap,
        val width: Int,
        val height: Int,
        /** A small software raster for the page analysis, or null. */
        val small: (longSide: Int) -> Bitmap?,
    ) : PageLoad

    /** The picture is too large to decode whole and is cut into tiles on demand. */
    class Tiled(
        val page: TilePage,
    ) : PageLoad

    /** The page could not be loaded; [error] says why. */
    class Failed(
        val error: Throwable?,
    ) : PageLoad
}

/** Where a page's decode lands: the width it is shown at and the budgets that decide whole against tiles. */
internal class PageSpec(
    val pageId: String,
    val targetWidthPx: Int,
)

/**
 * Loads a page through the reader's own Coil loader (ADR 0016). A plain page is fetched into the loader's disk cache first, without
 * decoding, so its size can be read from the header; the shared [PageDecoding.plan] then decides. A whole page is a sized Coil
 * request, which Coil decodes from the disk entry at the power of two sample size, keeps in the byte budgeted memory cache and
 * draws as a hardware bitmap. A tall page is cut into tiles over the disk entry. A scrambled page writes nothing to the disk cache, so
 * it is fetched and descrambled here, tiled from the bytes in memory (charged to the same budget) or decoded whole and cached.
 */
internal class PageLoader(
    context: Context,
    private val imageLoader: ImageLoader,
    private val resolver: () -> ImageRequestResolver,
    private val gateway: () -> ImageDescrambleGateway,
    private val client: Lazy<NetworkClient>,
    private val dispatchers: DispatcherProvider,
    private val budgets: ReaderBudgets,
    private val maxTextureSide: () -> Int,
    private val tilePool: TilePool,
) {
    private val appContext = context.applicationContext ?: context

    /** Loads [ref]. Never throws but for a cancellation; a failure is [PageLoad.Failed]. */
    suspend fun load(
        ref: ImageRef,
        spec: PageSpec,
    ): PageLoad =
        try {
            if (ref.scrambled) loadScrambled(ref, spec) else loadPlain(ref, spec)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            PageLoad.Failed(failure)
        } catch (
            @Suppress("TooGenericExceptionCaught") outOfMemory: OutOfMemoryError,
        ) {
            imageLoader.memoryCache?.clear()
            tilePool.clear()
            PageLoad.Failed(IOException("Out of memory", outOfMemory))
        }

    /**
     * The page if it is already decoded in memory for this width, or null. Not suspending, so a row coming back into view can show its
     * picture in the same frame it binds, with no placeholder in between.
     */
    fun peek(
        ref: ImageRef,
        spec: PageSpec,
    ): PageLoad.Whole? = if (ref.scrambled) null else fromMemory(ref, spec)

    /** Drops what is kept for [ref], so a retry fetches it again. Off the main thread, because it deletes a file. */
    suspend fun evict(
        ref: ImageRef,
        targetWidthPx: Int,
    ) {
        imageLoader.memoryCache?.remove(MemoryCache.Key(memoryCacheKey(ref, targetWidthPx, null)))
        withContext(dispatchers.io) { imageLoader.diskCache?.remove(diskCacheKey(ref)) }
    }

    private suspend fun loadPlain(
        ref: ImageRef,
        spec: PageSpec,
    ): PageLoad {
        fromMemory(ref, spec)?.let { return it }
        // A saved page or a sharper copy is a file already: it is planned from its own header and tiled when it is too tall to draw whole.
        if (ref.url.startsWith(FILE_PREFIX)) return loadFile(ref, spec, ref.url.removePrefix(FILE_PREFIX))
        // Without a disk cache the size is unknown, and a sized request still gives a picture (it cannot be tall enough to tile).
        val disk = imageLoader.diskCache ?: return wholeFromCoil(ref, spec, null)
        val key = diskCacheKey(ref)
        var found = withContext(dispatchers.io) { disk.openSnapshot(key) }
        if (found == null) {
            fetchToDisk(ref)
            found = withContext(dispatchers.io) { disk.openSnapshot(key) }
        }
        val snapshot = found ?: return wholeFromCoil(ref, spec, null)
        // The snapshot is closed here unless a tiled page takes it over, so a cancellation never leaves the entry open.
        var owned = true
        try {
            val path = snapshot.data.toString()
            val bounds = withContext(dispatchers.io) { boundsOf(path) }
            if (bounds == null) {
                withContext(dispatchers.io) { disk.remove(key) }
                throw IOException("The page is not a picture.")
            }
            return when (plan(bounds, spec)) {
                is PageDecodePlan.Whole -> {
                    snapshot.close()
                    owned = false
                    wholeFromCoil(ref, spec, bounds)
                }

                is PageDecodePlan.Tiles -> {
                    val decoder = withContext(dispatchers.io) { openRegionDecoder(path) }
                    owned = false
                    PageLoad.Tiled(TilePage(spec.pageId, bounds.width, bounds.height, decoder, tilePool) { snapshot.close() })
                }
            }
        } finally {
            if (owned) snapshot.close()
        }
    }

    private suspend fun loadFile(
        ref: ImageRef,
        spec: PageSpec,
        path: String,
    ): PageLoad {
        val bounds = withContext(dispatchers.io) { boundsOf(path) } ?: throw IOException("The page is not a picture.")
        return when (plan(bounds, spec)) {
            is PageDecodePlan.Whole -> {
                wholeFromCoil(ref, spec, bounds)
            }

            is PageDecodePlan.Tiles -> {
                val decoder = withContext(dispatchers.io) { openRegionDecoder(path) }
                PageLoad.Tiled(TilePage(spec.pageId, bounds.width, bounds.height, decoder, tilePool) {})
            }
        }
    }

    private suspend fun loadScrambled(
        ref: ImageRef,
        spec: PageSpec,
    ): PageLoad {
        fromMemory(ref, spec)?.let { return it }
        val bytes =
            withContext(dispatchers.io) { fetchDescrambled(client.value, resolver().resolve(ref), gateway()) }
        val bounds = withContext(dispatchers.default) { boundsOf(bytes) } ?: throw IOException("The page is not a picture.")
        return when (val plan = plan(bounds, spec)) {
            is PageDecodePlan.Whole -> {
                val options = BitmapFactory.Options().apply { inSampleSize = plan.sampleSize }
                val bitmap =
                    withContext(dispatchers.default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }
                        ?: throw IOException("The page could not be decoded.")
                imageLoader.memoryCache?.set(
                    MemoryCache.Key(memoryCacheKey(ref, spec.targetWidthPx, null)),
                    MemoryCache.Value(bitmap.asImage()),
                )
                PageLoad.Whole(bitmap, bounds.width, bounds.height) { side -> scaledDown(bitmap, side) }
            }

            is PageDecodePlan.Tiles -> {
                val decoder = withContext(dispatchers.default) { openRegionDecoder(bytes) }
                val chargeKey = MemoryCache.Key(SCRAMBLED_PREFIX + spec.pageId)
                imageLoader.memoryCache?.set(chargeKey, MemoryCache.Value(HeldBytes(bytes.size.toLong())))
                PageLoad.Tiled(
                    TilePage(spec.pageId, bounds.width, bounds.height, decoder, tilePool) {
                        imageLoader.memoryCache?.remove(chargeKey)
                    },
                )
            }
        }
    }

    // A page already decoded for this width needs neither the disk nor the network. Its own size is that of the bitmap's shape.
    private fun fromMemory(
        ref: ImageRef,
        spec: PageSpec,
    ): PageLoad.Whole? {
        val image = imageLoader.memoryCache?.get(MemoryCache.Key(memoryCacheKey(ref, spec.targetWidthPx, null)))?.image ?: return null
        val bitmap = bitmapOf(image) ?: return null
        val key = diskCacheKey(ref)
        // A cached bitmap is a hardware one and cannot be read back, so the small raster comes from the disk entry when there is one.
        return PageLoad.Whole(bitmap, bitmap.width, bitmap.height) { side -> smallFromDisk(key, side) ?: scaledDown(bitmap, side) }
    }

    private suspend fun wholeFromCoil(
        ref: ImageRef,
        spec: PageSpec,
        bounds: PageDims?,
    ): PageLoad.Whole {
        val request =
            ImageRequest
                .Builder(appContext)
                .data(ref)
                .size(Size(Dimension.Pixels(spec.targetWidthPx), Dimension.Undefined))
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .build()
        return when (val result = imageLoader.execute(request)) {
            is SuccessResult -> {
                val bitmap = bitmapOf(result.image) ?: throw IOException("The page could not be decoded.")
                val key = diskCacheKey(ref)
                PageLoad.Whole(bitmap, bounds?.width ?: bitmap.width, bounds?.height ?: bitmap.height) { side ->
                    smallFromDisk(key, side)
                }
            }

            is ErrorResult -> {
                throw result.throwable
            }
        }
    }

    // The bytes arrive in the disk cache and are not decoded: the size is read from the header next.
    private suspend fun fetchToDisk(ref: ImageRef) {
        val request =
            ImageRequest
                .Builder(appContext)
                .data(ref)
                .size(1, 1)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .decoderFactory(FetchOnlyDecoderFactory)
                .build()
        val result = imageLoader.execute(request)
        if (result is ErrorResult) throw result.throwable
    }

    private fun plan(
        bounds: PageDims,
        spec: PageSpec,
    ): PageDecodePlan = PageDecoding.plan(bounds.width, bounds.height, spec.targetWidthPx, budgets, maxTextureSide())

    private fun smallFromDisk(
        key: String,
        longSide: Int,
    ): Bitmap? {
        val snapshot = imageLoader.diskCache?.openSnapshot(key) ?: return null
        return snapshot.use {
            val path = it.data.toString()
            val bounds = boundsOf(path) ?: return null
            val options = BitmapFactory.Options().apply { inSampleSize = sampleFor(maxOf(bounds.width, bounds.height), longSide) }
            BitmapFactory.decodeFile(path, options)
        }
    }

    private fun bitmapOf(image: Image): Bitmap? = (image as? BitmapImage)?.bitmap ?: runCatching { image.toBitmap() }.getOrNull()

    private fun scaledDown(
        bitmap: Bitmap,
        longSide: Int,
    ): Bitmap? {
        if (bitmap.config == Bitmap.Config.HARDWARE) return null
        val scale = longSide.toFloat() / maxOf(bitmap.width, bitmap.height)
        if (scale >= 1f) return bitmap
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    /** The memory budget's view of the bytes of a scrambled tiled page: they count in the page cache until the page is released. */
    private class HeldBytes(
        override val size: Long,
    ) : Image {
        override val width: Int get() = 1
        override val height: Int get() = 1
        override val shareable: Boolean get() = true

        override fun draw(canvas: android.graphics.Canvas) = Unit
    }

    private companion object {
        const val SCRAMBLED_PREFIX = "reader_scrambled:"
        const val FILE_PREFIX = "file://"

        fun boundsOf(path: String): PageDims? {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            return dims(options)
        }

        fun boundsOf(bytes: ByteArray): PageDims? {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            return dims(options)
        }

        fun dims(options: BitmapFactory.Options): PageDims? =
            if (options.outWidth > 0 &&
                options.outHeight > 0
            ) {
                PageDims(options.outWidth, options.outHeight)
            } else {
                null
            }

        @Suppress("DEPRECATION")
        fun openRegionDecoder(path: String): BitmapRegionDecoder = BitmapRegionDecoder.newInstance(path, false)

        @Suppress("DEPRECATION")
        fun openRegionDecoder(bytes: ByteArray): BitmapRegionDecoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)

        fun sampleFor(
            longSide: Int,
            wanted: Int,
        ): Int {
            var sample = 1
            while (longSide / (sample * 2) >= wanted) sample *= 2
            return sample
        }
    }
}

/**
 * Fetches a page into the disk cache and decodes nothing: the decoder reads no byte and answers a 1 by 1 placeholder, and it closes
 * the source, which would otherwise keep the disk entry open. The caller reads the size from the entry's header.
 */
internal object FetchOnlyDecoderFactory : Decoder.Factory {
    override fun create(
        result: SourceFetchResult,
        options: Options,
        imageLoader: ImageLoader,
    ): Decoder =
        object : Decoder {
            override suspend fun decode(): DecodeResult {
                result.source.close()
                return DecodeResult(Placeholder, true)
            }
        }

    private object Placeholder : Image {
        override val size: Long get() = 0L
        override val width: Int get() = 1
        override val height: Int get() = 1
        override val shareable: Boolean get() = true

        override fun draw(canvas: android.graphics.Canvas) = Unit
    }
}
