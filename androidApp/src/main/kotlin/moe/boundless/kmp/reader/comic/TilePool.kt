package moe.boundless.kmp.reader.comic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.reader.PageDecoding

/**
 * The decoded tiles of every tiled page of one reader, in one small LRU bounded by bytes. A tile is a bitmap of at most 512 pixels a
 * side; the tiles that leave the viewport are the first to be dropped, so a 900 by 16000 page costs a handful of megabytes.
 */
internal class TilePool(
    maxBytes: Long,
    private val scope: CoroutineScope,
    private val decodeDispatcher: CoroutineDispatcher,
) {
    private data class Key(
        val page: String,
        val tile: Long,
    )

    private val cache =
        object : LruCache<Key, Bitmap>(maxBytes.coerceIn(MIN_BYTES, Int.MAX_VALUE.toLong()).toInt()) {
            override fun sizeOf(
                key: Key,
                value: Bitmap,
            ): Int = value.allocationByteCount
        }

    /** The decoded tile, or null while it is not there. */
    fun get(
        page: String,
        tile: TileSpec,
    ): Bitmap? = cache.get(Key(page, tile.key))

    internal fun put(
        page: String,
        tile: TileSpec,
        bitmap: Bitmap,
    ) {
        cache.put(Key(page, tile.key), bitmap)
    }

    /** Forgets every tile of [page], when the page is released. */
    internal fun drop(page: String) {
        for (key in cache.snapshot().keys) if (key.page == page) cache.remove(key)
    }

    /** Starts a decode on the bounded dispatcher and gives the result back on the caller's thread, the main one. */
    internal fun launchDecode(
        block: suspend () -> Bitmap?,
        deliver: (Bitmap?) -> Unit,
    ): Job =
        scope.launch {
            val bitmap =
                try {
                    withContext(decodeDispatcher) { block() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (
                    @Suppress("TooGenericExceptionCaught") failure: Exception,
                ) {
                    null
                } catch (
                    @Suppress("TooGenericExceptionCaught") outOfMemory: OutOfMemoryError,
                ) {
                    cache.evictAll()
                    null
                }
            deliver(bitmap)
        }

    // Freeing a decoder waits for a tile that is being cut, and closing an entry touches the disk, so neither is done on the main thread.
    private val disposal = CoroutineScope(SupervisorJob() + decodeDispatcher)

    /** Runs [work] off the main thread, outside the scope of the reader, so it finishes even when the reader has closed. */
    internal fun dispose(work: () -> Unit) {
        disposal.launch { work() }
    }

    /** Empties the pool, when the reader closes. */
    fun clear() {
        cache.evictAll()
    }

    private companion object {
        const val MIN_BYTES = 1L shl 20
    }
}

/**
 * One tall page held as an encoded source that tiles are cut from. The tile source is the page's disk cache entry (a plain page) or
 * the descrambled bytes (a scrambled page, which writes nothing to disk), and [release] frees it with the page: the decoder is
 * recycled, the entry's snapshot is closed, and the memory budget's charge for the bytes is given back.
 */
internal class TilePage(
    val id: String,
    val sourceWidth: Int,
    val sourceHeight: Int,
    private val decoder: BitmapRegionDecoder,
    private val pool: TilePool,
    private val onRelease: () -> Unit,
) {
    private val lock = Any()

    @Volatile
    private var released = false

    // The page decoded whole, which tiles are cut from while it fits the budget. Written under [lock], read without it on the main
    // thread, which must not wait out a decode that holds the lock for seconds.
    @Volatile
    private var whole: Bitmap? = null
    private var wholeFailed = false
    private val inFlight = HashMap<Long, Job>()
    private var placeholderRequested = false

    // The whole page at a small size, drawn under the tiles so one that is not there yet, or that the pool let go and a scroll back over the
    // page asks for again, is never a hole. Read on the main thread, set on it.
    @Volatile
    var placeholder: Bitmap? = null
        private set

    /** The decoded tile, or null. */
    fun cached(tile: TileSpec): Bitmap? = pool.get(id, tile)

    /** Whether the page is decoded whole, so any tile is cut from memory at once. */
    val isDecoded: Boolean get() = whole != null

    /** What the page decoded whole costs, nothing while it is not. */
    val decodedBytes: Long get() = whole?.allocationByteCount?.toLong() ?: 0L

    /**
     * Decodes the page whole now, off the main thread, so its sharp tiles are cut from memory from the first one and the blurry small
     * copy shows as briefly as can be.
     */
    fun warm(onReady: () -> Unit) {
        if (released) return
        pool.launchDecode({
            synchronized(lock) {
                if (!released && !wholeFailed && whole == null) whole = decodeWhole()
            }
            null
        }) { if (!released) onReady() }
    }

    /** Asks for [tile] unless it is on its way. [onReady] runs on the main thread when it has landed. */
    fun request(
        tile: TileSpec,
        onReady: () -> Unit,
    ) {
        if (released || inFlight.containsKey(tile.key) || pool.get(id, tile) != null) return
        // A page decoded whole cuts its tile at once, on this thread: a copy of at most 512 pixels a side, so the sharp tile is there in
        // the frame that asks for it and nothing blurry is drawn in its place.
        if (isDecoded) {
            val cut = cutFromWhole(tile)
            if (cut != null) {
                pool.put(id, tile, cut)
                onReady()
                return
            }
        }
        inFlight[tile.key] =
            pool.launchDecode({ decode(tile) }) { bitmap ->
                inFlight.remove(tile.key)
                if (bitmap != null && !released) {
                    pool.put(id, tile, bitmap)
                    onReady()
                }
            }
    }

    /** Stops the decodes of tiles that are no longer wanted: the ones not in [wanted] go, so those on screen are not queued behind them. */
    fun keepOnly(wanted: Set<Long>) {
        val pending = inFlight.entries.iterator()
        while (pending.hasNext()) {
            val entry = pending.next()
            if (entry.key !in wanted) {
                entry.value.cancel()
                pending.remove()
            }
        }
    }

    /** Asks once for the small copy of the whole page. [onReady] runs on the main thread when it has landed. */
    fun requestPlaceholder(onReady: () -> Unit) {
        if (released || placeholderRequested) return
        placeholderRequested = true
        pool.launchDecode({ small(PageDecoding.placeholderLongestSide(sourceWidth, sourceHeight)) }) { bitmap ->
            if (bitmap != null && !released) {
                placeholder = bitmap
                onReady()
            }
        }
    }

    /** A small raster of the whole page for the background sample, at most [longSide] pixels on its long side. */
    fun small(longSide: Int): Bitmap? =
        synchronized(lock) {
            if (released) return null
            var sample = 1
            while (maxOf(sourceWidth, sourceHeight) / (sample * 2) >= longSide) sample *= 2
            decoder.decodeRegion(Rect(0, 0, sourceWidth, sourceHeight), BitmapFactory.Options().apply { inSampleSize = sample })
        }

    /** Frees the source and forgets the tiles. Calling it twice is harmless. */
    fun release() {
        if (released) return
        released = true
        for (job in inFlight.values) job.cancel()
        inFlight.clear()
        pool.drop(id)
        pool.dispose {
            synchronized(lock) {
                decoder.recycle()
                whole?.recycle()
                whole = null
                placeholder = null
            }
            onRelease()
        }
    }

    private fun decode(tile: TileSpec): Bitmap? =
        cutFromWhole(tile)
            ?: synchronized(lock) {
                if (released) return null
                decoder.decodeRegion(
                    Rect(tile.left, tile.top, tile.right, tile.bottom),
                    BitmapFactory.Options().apply { inSampleSize = tile.level },
                )
            }

    // A WebP region decode runs the decoder from the top of the picture down to the tile, so a tall page cut tile by tile spends its
    // time decoding and the tiles pop in one by one. The page is decoded once and its tiles are cut from that, as long as it fits.
    private fun cutFromWhole(tile: TileSpec): Bitmap? {
        if (released) return null
        // The main thread cuts from a page already decoded and so never waits on a region decode or the small raster.
        val source =
            whole ?: synchronized(lock) {
                if (released || wholeFailed) return null
                whole ?: decodeWhole()?.also { whole = it }
            } ?: return null
        val width = tile.right - tile.left
        val height = tile.bottom - tile.top
        val cut = Bitmap.createBitmap(source, tile.left, tile.top, width, height)
        if (tile.level == 1) return cut
        val scaled = Bitmap.createScaledBitmap(cut, (width + tile.level - 1) / tile.level, (height + tile.level - 1) / tile.level, true)
        if (scaled !== cut) cut.recycle()
        return scaled
    }

    private fun decodeWhole(): Bitmap? {
        if (sourceWidth.toLong() * sourceHeight * BYTES_PER_PIXEL > WHOLE_MAX_BYTES) {
            wholeFailed = true
            return null
        }
        val bitmap =
            try {
                decoder.decodeRegion(Rect(0, 0, sourceWidth, sourceHeight), BitmapFactory.Options())
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                null
            } catch (
                @Suppress("TooGenericExceptionCaught") outOfMemory: OutOfMemoryError,
            ) {
                null
            }
        if (bitmap == null) wholeFailed = true
        return bitmap
    }

    private companion object {
        const val BYTES_PER_PIXEL = 4L
        const val WHOLE_MAX_BYTES = 112L shl 20
    }
}

/**
 * Keeps the last few tall pages open, and decoded, after they scroll away, so a scroll back over one draws its sharp tiles at once
 * instead of the blurry small copy while the page is decoded again. The least recent goes past [maxPages] or [maxDecodedBytes].
 */
internal class TilePageRetainer(
    private val maxPages: Int,
    private val maxDecodedBytes: Long,
) {
    private val pages = LinkedHashMap<String, TilePage>()

    /** The page kept under [key], handed back and no longer kept, or null. */
    fun take(key: String): TilePage? = pages.remove(key)

    /** Keeps [page] under [key], letting the least recent ones go past the limits. */
    fun keep(
        key: String,
        page: TilePage,
    ) {
        pages.remove(key)?.takeIf { it !== page }?.release()
        pages[key] = page
        while (pages.size > maxPages || (pages.size > 1 && pages.values.sumOf { it.decodedBytes } > maxDecodedBytes)) {
            val oldest = pages.keys.first()
            pages.remove(oldest)?.release()
        }
    }

    val count: Int get() = pages.size

    /** Frees every page, when the reader closes. */
    fun clear() {
        for (page in pages.values) page.release()
        pages.clear()
    }
}
