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

    // The tall pages held decoded whole, least recently used first, and what each costs. Every row the list keeps bound holds one,
    // and so does every page kept after it scrolled away, so a chapter of tall pages held a dozen at once with no limit.
    private val wholes = LinkedHashMap<TilePage, WholeHold>(WHOLES_AT_FIRST, WHOLES_LOAD, true)
    private val wholeLimit = maxBytes.coerceAtLeast(MIN_BYTES) * WHOLE_POOLS
    private var wholeBytes = 0L

    private class WholeHold(
        val bytes: Long,
    ) {
        // False while the page is still being decoded. Such a page is not asked to let go: it would decode for nothing.
        var settled = false
    }

    /**
     * Makes room for [page] decoded whole at [bytes]: the pages used longest ago let their whole copies go, and cut their tiles
     * from the file again if they are read again. False when the room is held by pages still being decoded.
     */
    internal fun reserveWhole(
        page: TilePage,
        bytes: Long,
    ): Boolean {
        val dropped = ArrayList<TilePage>()
        val reserved =
            synchronized(wholes) {
                val held = wholes.entries.iterator()
                while (wholeBytes + bytes > wholeLimit && held.hasNext()) {
                    val oldest = held.next()
                    if (oldest.key === page || !oldest.value.settled) continue
                    wholeBytes -= oldest.value.bytes
                    dropped += oldest.key
                    held.remove()
                }
                // One page always fits, however large, when nothing else is held.
                if (wholeBytes + bytes > wholeLimit && wholes.isNotEmpty()) {
                    false
                } else {
                    wholes.put(page, WholeHold(bytes))?.let { wholeBytes -= it.bytes }
                    wholeBytes += bytes
                    true
                }
            }
        for (other in dropped) other.dropWhole()
        return reserved
    }

    /** Marks [page] as decoded, so its whole copy may be let go for another page from now on. */
    internal fun settleWhole(page: TilePage) {
        synchronized(wholes) { wholes[page]?.settled = true }
    }

    /** Counts [page] as just used, so the pages on screen are the last to lose their whole copies. */
    internal fun touchWhole(page: TilePage) {
        synchronized(wholes) { wholes[page] }
    }

    /** Gives back the room [page] held, when its decode failed or the page is released. */
    internal fun returnWhole(page: TilePage) {
        synchronized(wholes) { wholes.remove(page)?.let { wholeBytes -= it.bytes } }
    }

    private companion object {
        const val MIN_BYTES = 1L shl 20

        // Whole pages may take twice what the tiles take. Two of the largest pages fit even on the light tier, so the two decode
        // threads never wait on each other.
        const val WHOLE_POOLS = 2L
        const val WHOLES_AT_FIRST = 16
        const val WHOLES_LOAD = 0.75f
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
                if (!released && !wholeFailed && whole == null) decodeWhole()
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
        val decoded = whole
        if (decoded != null) {
            // Only ever from a page already decoded: this thread never decodes one. A cut that fails is left to the decode below.
            val cut =
                try {
                    cut(tile, decoded)
                } catch (
                    @Suppress("TooGenericExceptionCaught", "SwallowedException") failure: RuntimeException,
                ) {
                    null
                } catch (
                    @Suppress("TooGenericExceptionCaught", "SwallowedException") outOfMemory: OutOfMemoryError,
                ) {
                    null
                }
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
            // A narrow page asks for its own full size here, which for a tall one is a second copy as large as the page.
            while ((sourceWidth / sample).toLong() * (sourceHeight / sample) * BYTES_PER_PIXEL > SMALL_MAX_BYTES) sample *= 2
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
            // After the lock, so a decode that was under way has made its claim before the claim is given back.
            pool.returnWhole(this)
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
                whole ?: decodeWhole()
            } ?: return null
        return cut(tile, source)
    }

    private fun cut(
        tile: TileSpec,
        source: Bitmap,
    ): Bitmap {
        pool.touchWhole(this)
        val width = tile.right - tile.left
        val height = tile.bottom - tile.top
        val cut = Bitmap.createBitmap(source, tile.left, tile.top, width, height)
        if (tile.level == 1) return cut
        val scaled = Bitmap.createScaledBitmap(cut, (width + tile.level - 1) / tile.level, (height + tile.level - 1) / tile.level, true)
        // A tile that covers the whole page is the page itself, not a copy, and must outlive this cut.
        if (scaled !== cut && cut !== source) cut.recycle()
        return scaled
    }

    /** Lets the whole copy go for another page. Not recycled: a cut may be reading it on another thread, so the collector frees it. */
    internal fun dropWhole() {
        whole = null
    }

    // Called under [lock]. Keeps the page in [whole] itself, before the pool is told it may be let go again.
    private fun decodeWhole(): Bitmap? {
        val cost = sourceWidth.toLong() * sourceHeight * BYTES_PER_PIXEL
        if (cost > WHOLE_MAX_BYTES) {
            wholeFailed = true
            return null
        }
        // No room for now: this tile is cut from the file, and a later one asks again.
        if (!pool.reserveWhole(this, cost)) return null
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
        if (bitmap == null) {
            wholeFailed = true
            pool.returnWhole(this)
        } else {
            whole = bitmap
            pool.settleWhole(this)
        }
        return bitmap
    }

    private companion object {
        const val BYTES_PER_PIXEL = 4L
        const val WHOLE_MAX_BYTES = 112L shl 20
        const val SMALL_MAX_BYTES = 16L shl 20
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
