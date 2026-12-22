package app.inkstone.ios

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.face.LocalCoverPixels
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.images.ImageSizeBuckets
import moe.boundless.core.images.RequestHeaders
import moe.boundless.core.model.reader.PageDecoding
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.IRect
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.koin.compose.koinInject
import kotlin.math.roundToInt
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.random.Random
import org.jetbrains.skia.Image as SkiaImage

/**
 * Covers and pages for the iPhone: fetched through the engine (its resolver adds a source's headers and saved session, its gateway
 * puts scrambled pages back in order), kept as files in Caches and decoded by Skia at about the size they are drawn. Pictures in
 * memory are capped by bytes, one request serves everyone waiting for the same picture, and a picture nobody waits for any more
 * is not decoded.
 */
internal class IosImageLoader(
    private val resolver: ImageRequestResolver,
    private val gateway: ImageDescrambleGateway,
    private val client: HttpClient,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val inFlight = HashMap<String, Flight<ImageBitmap>>()
    private val pagesInFlight = HashMap<String, Flight<PageBands>>()
    private val memory = LinkedHashMap<String, ImageBitmap>()
    private var memoryBytes = 0L

    // Skia unpacks a whole picture before it scales it, hundreds of MB for a tall page, so pages are decoded one at a time.
    private val pageDecodes = Semaphore(1)
    private val coverDecodes = Semaphore(COVER_DECODES)

    /** Bytes of pictures decoded since the collector was last asked to run. */
    private var decodedSinceCollect = 0L

    /**
     * The picture at [ref], scaled down to the size bucket of [longestSidePx]. A reader page passes [pageWidth] instead: it is sized
     * by its width, since a webtoon strip is many times taller than wide, and it is not kept in memory because it can be tens of MB.
     */
    suspend fun load(
        ref: ImageRef,
        longestSidePx: Int,
        pageWidth: Boolean = false,
    ): ImageBitmap? {
        val key = ImageCacheKey.sized(ImageCacheKey.of(ref), longestSidePx) + if (pageWidth) PAGE_SUFFIX else ""
        val flight: Flight<ImageBitmap>
        lock.withLock {
            memory.remove(key)?.let { hit ->
                memory[key] = hit
                return hit
            }
            flight =
                inFlight[key] ?: Flight<ImageBitmap>().also { started ->
                    inFlight[key] = started
                    scope.launch { finish(key, started, ref, longestSidePx, pageWidth) }
                }
            flight.waiters++
        }
        try {
            return flight.result.await()
        } finally {
            // A caller that left early (its page scrolled away) no longer counts, so the picture is not decoded for nobody.
            if (!flight.result.isCompleted) withContext(NonCancellable) { lock.withLock { flight.waiters-- } }
        }
    }

    /**
     * A reader page for the strip, [widthPx] wide and cut into bands down its height. A strip page can be twenty screens tall: as
     * one picture it is one block of memory that size and one texture that size, as bands only the ones on screen are drawn.
     */
    suspend fun loadBands(
        ref: ImageRef,
        widthPx: Int,
    ): PageBands? {
        val key = ImageCacheKey.sized(ImageCacheKey.of(ref), widthPx) + BANDS_SUFFIX
        val flight: Flight<PageBands>
        lock.withLock {
            flight =
                pagesInFlight[key] ?: Flight<PageBands>().also { started ->
                    pagesInFlight[key] = started
                    scope.launch { finishBands(key, started, ref, widthPx) }
                }
            flight.waiters++
        }
        try {
            return flight.result.await()
        } finally {
            if (!flight.result.isCompleted) withContext(NonCancellable) { lock.withLock { flight.waiters-- } }
        }
    }

    /** Makes sure the picture is in the disk cache without holding its bytes, which is all Cache Ahead needs. */
    suspend fun warm(ref: ImageRef): Boolean {
        if (localFile(ref.url) != null) return true
        val file = IosPaths.images / fileName(ImageCacheKey.of(ref))
        if (withContext(Dispatchers.IO) { runCatching { fileSystem.exists(file) }.getOrDefault(false) }) return true
        val fetched = fetch(ref) ?: return false
        withContext(Dispatchers.IO) { store(file, fetched) }
        return true
    }

    /** Lets go of the covers kept in memory, for when the system says memory is short. */
    suspend fun trim() {
        lock.withLock {
            memory.clear()
            memoryBytes = 0
            decodedSinceCollect = 0
        }
        collectSoon()
    }

    /** The bytes of a picture, from the disk cache or the network, for the reader's page sizes. */
    suspend fun bytes(ref: ImageRef): ByteArray? {
        localFile(ref.url)?.let { return withContext(Dispatchers.IO) { readOrNull(it) } }
        val file = IosPaths.images / fileName(ImageCacheKey.of(ref))
        withContext(Dispatchers.IO) { readOrNull(file) }?.let { return it }
        val fetched = fetch(ref) ?: return null
        withContext(Dispatchers.IO) { store(file, fetched) }
        return fetched
    }

    private suspend fun finish(
        key: String,
        flight: Flight<ImageBitmap>,
        ref: ImageRef,
        longestSidePx: Int,
        pageWidth: Boolean,
    ) {
        val result =
            try {
                produce(key, flight, ref, longestSidePx, pageWidth)
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                // A timeout inside the fetch arrives as a cancellation as well. Nothing cancels this scope, so it is a failed picture.
                null
            }
        lock.withLock {
            if (inFlight[key] === flight) inFlight.remove(key)
            if (result != null) {
                if (!pageWidth) keep(key, result)
                decodedSinceCollect += sizeOf(result)
                if (decodedSinceCollect > COLLECT_AFTER_BYTES) {
                    decodedSinceCollect = 0
                    collectSoon()
                }
            }
        }
        flight.result.complete(result)
    }

    private suspend fun finishBands(
        key: String,
        flight: Flight<PageBands>,
        ref: ImageRef,
        widthPx: Int,
    ) {
        val result =
            try {
                val bytes = bytes(ref)
                if (bytes == null) {
                    null
                } else {
                    pageDecodes.withPermit {
                        if (!wanted(key, flight, pagesInFlight)) return@withPermit null
                        val page = decodeBands(bytes, widthPx)?.takeIf { it.width > 0 && it.height > 0 && it.bands.isNotEmpty() }
                        if (page == null) forget(ref)
                        page
                    }
                }
            } catch (
                @Suppress("TooGenericExceptionCaught", "SwallowedException") e: Exception,
            ) {
                null
            }
        lock.withLock {
            if (pagesInFlight[key] === flight) pagesInFlight.remove(key)
            if (result != null) {
                decodedSinceCollect += result.bytes
                if (decodedSinceCollect > COLLECT_AFTER_BYTES) {
                    decodedSinceCollect = 0
                    collectSoon()
                }
            }
        }
        flight.result.complete(result)
    }

    private suspend fun produce(
        key: String,
        flight: Flight<ImageBitmap>,
        ref: ImageRef,
        longestSidePx: Int,
        pageWidth: Boolean,
    ): ImageBitmap? {
        val bytes = bytes(ref) ?: return null
        val gate = if (pageWidth) pageDecodes else coverDecodes
        return gate.withPermit {
            // The reader may have scrolled on while this one waited its turn.
            if (!wanted(key, flight, inFlight)) return@withPermit null
            val picture = decode(bytes, longestSidePx, pageWidth)?.takeIf { it.width > 0 && it.height > 0 }
            // A file cut short by an earlier end of the app would fail for good, so it is fetched again next time.
            if (picture == null) forget(ref)
            picture
        }
    }

    // Whether anyone still waits for [flight]. One nobody waits for is taken off the list here, so a later caller starts afresh.
    private suspend fun <T : Any> wanted(
        key: String,
        flight: Flight<T>,
        flights: HashMap<String, Flight<T>>,
    ): Boolean =
        lock.withLock {
            if (flight.waiters > 0) return@withLock true
            if (flights[key] === flight) flights.remove(key)
            false
        }

    // Written beside its place and moved in whole, so a write the app did not live to finish leaves no half picture behind.
    private fun store(
        file: Path,
        bytes: ByteArray,
    ) {
        val part = "$file.${Random.nextLong().toULong().toString(HEX)}$PART_SUFFIX".toPath()
        runCatching {
            fileSystem.write(part) { write(bytes) }
            fileSystem.atomicMove(part, file)
        }.onFailure { runCatching { fileSystem.delete(part) } }
    }

    private suspend fun forget(ref: ImageRef) {
        if (localFile(ref.url) != null) return
        val file = IosPaths.images / fileName(ImageCacheKey.of(ref))
        withContext(Dispatchers.IO) { runCatching { fileSystem.delete(file) } }
    }

    private fun keep(
        key: String,
        bitmap: ImageBitmap,
    ) {
        memory[key] = bitmap
        memoryBytes += sizeOf(bitmap)
        val keys = memory.keys.iterator()
        while (memoryBytes > MEMORY_BYTES && keys.hasNext()) {
            val oldest = keys.next()
            if (oldest == key) continue
            memory[oldest]?.let { memoryBytes -= sizeOf(it) }
            keys.remove()
        }
    }

    private suspend fun fetch(ref: ImageRef): ByteArray? {
        val request = resolver.resolve(ref)
        val response =
            try {
                client.get(request.url) {
                    headers { RequestHeaders.forNetwork(request).forEach { (name, value) -> append(name, value) } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                return null
            }
        if (!response.status.isSuccess()) return null
        val bytes = response.readRawBytes()
        if (!request.descramble) return bytes
        val headers = RequestHeaders.ofResponse(response.headers.entries().associate { it.key to it.value })
        return when (val put = gateway.descramble(bytes, headers, request.recipe)) {
            is Outcome.Success -> put.value
            is Outcome.Failure -> null
        }
    }

    private fun readOrNull(file: Path): ByteArray? = runCatching { fileSystem.read(file) { readByteArray() } }.getOrNull()

    private fun localFile(url: String): Path? = if (url.startsWith(FILE_PREFIX)) url.removePrefix(FILE_PREFIX).toPath() else null

    private fun fileName(key: String): String = key.encodeUtf8().sha256().hex()

    // Pages the reader has scrolled past are only freed when Kotlin's collector runs, and it runs by Kotlin's own memory, which
    // these pictures barely touch. Asking it after every few hundred MB of pictures keeps a long infinite scroll from piling up.
    @OptIn(NativeRuntimeApi::class)
    private fun collectSoon() = GC.schedule()

    private fun sizeOf(bitmap: ImageBitmap): Long = bitmap.width.toLong() * bitmap.height * BYTES_PER_PIXEL

    /** One picture on its way, and how many callers still wait for it. [waiters] is read and written under the loader's lock. */
    private class Flight<T : Any> {
        val result = CompletableDeferred<T?>()
        var waiters = 0
    }

    companion object {
        private const val FILE_PREFIX = "file://"
        private const val PAGE_SUFFIX = "@page"
        private const val BANDS_SUFFIX = "@bands"

        /** How tall one band of a strip page is, in its own pixels: about 10 MB at a phone's width. */
        private const val BAND_PX = 2048
        private const val PART_SUFFIX = ".part"
        private const val HEX = 16
        private const val MEMORY_BYTES = 64L * 1024 * 1024
        private const val COVER_DECODES = 3

        /** The most a picture may take unpacked, before it is scaled. Past this it is not opened at all. */
        private const val SOURCE_BYTES = 400L * 1024 * 1024

        /** The most one decoded reader page may take, about 1200 by 14000 pixels. */
        private const val PAGE_BYTES = 64L * 1024 * 1024

        /** The longest side Metal can draw as one picture. */
        private const val MAX_TEXTURE_SIDE = 16384

        private const val COLLECT_AFTER_BYTES = 128L * 1024 * 1024

        /**
         * Decodes [bytes] and scales them down to the size bucket of [sidePx], or keeps them whole when they are near it. [sidePx] is
         * the longest side, or the width for a reader page.
         */
        fun decode(
            bytes: ByteArray,
            sidePx: Int,
            pageWidth: Boolean = false,
        ): ImageBitmap? {
            val image =
                try {
                    SkiaImage.makeFromEncoded(bytes)
                } catch (e: IllegalArgumentException) {
                    return null
                }
            // Drawn straight into one bitmap, and the encoded picture let go at once: each copy of a tall page is tens of MB, and
            // Kotlin's collector does not count Skia's memory, so copies left for it piled up and the reader ran out.
            try {
                if (image.width <= 0 || image.height <= 0) return null
                if (image.width.toLong() * image.height * BYTES_PER_PIXEL > SOURCE_BYTES) return null
                val bucket = ImageSizeBuckets.bucketFor(sidePx)
                val (width, height) =
                    if (pageWidth) {
                        val target = if (image.width <= bucket + bucket / 2) image.width else bucket
                        PageDecoding.wholeSize(image.width, image.height, target, PAGE_BYTES, MAX_TEXTURE_SIDE)
                    } else {
                        val longest = maxOf(image.width, image.height)
                        val scale = if (longest <= bucket + bucket / 2) 1.0 else bucket.toDouble() / longest
                        maxOf(1, (image.width * scale).roundToInt()) to maxOf(1, (image.height * scale).roundToInt())
                    }
                val bitmap = raster(image, width, height) ?: return null
                bitmap.setImmutable()
                return bitmap.asComposeImageBitmap()
            } finally {
                image.close()
            }
        }

        /**
         * Decodes [bytes] as a strip page for a column [widthPx] wide (never enlarged) and cuts it into bands of [BAND_PX]. The page
         * is unpacked once, as the desktop reader does it.
         */
        fun decodeBands(
            bytes: ByteArray,
            widthPx: Int,
        ): PageBands? {
            val image =
                try {
                    SkiaImage.makeFromEncoded(bytes)
                } catch (e: IllegalArgumentException) {
                    return null
                }
            val whole =
                try {
                    if (image.width <= 0 || image.height <= 0) return null
                    if (image.width.toLong() * image.height * BYTES_PER_PIXEL > SOURCE_BYTES) return null
                    val bucket = ImageSizeBuckets.bucketFor(widthPx)
                    val target = if (image.width <= bucket + bucket / 2) image.width else bucket
                    // No band is a giant texture, so only the page's whole size is held down, not its longest side.
                    val (width, height) = PageDecoding.wholeSize(image.width, image.height, target, PAGE_BYTES, Int.MAX_VALUE)
                    raster(image, width, height) ?: return null
                } finally {
                    image.close()
                }
            whole.setImmutable()
            try {
                val width = whole.width
                val height = whole.height
                val bands = ArrayList<ImageBitmap>((height + BAND_PX - 1) / BAND_PX)
                var top = 0
                while (top < height) {
                    val tall = minOf(BAND_PX, height - top)
                    // A band is a window on the page's own pixels, not a copy of them: the page stays one block of memory, held
                    // for as long as any band is, and only a band that is drawn becomes a texture.
                    val band = Bitmap()
                    if (!whole.extractSubset(band, IRect.makeXYWH(0, top, width, tall))) {
                        band.close()
                        return null
                    }
                    bands += band.asComposeImageBitmap()
                    top += tall
                }
                return PageBands(width, height, bands)
            } finally {
                whole.close()
            }
        }

        // [image] drawn at [width] by [height] into one bitmap, or null when there is no memory for it. Drawn straight into the
        // bitmap: each copy of a tall page is tens of MB, and Kotlin's collector does not count Skia's memory.
        private fun raster(
            image: SkiaImage,
            width: Int,
            height: Int,
        ): Bitmap? {
            val bitmap = Bitmap()
            if (!bitmap.allocN32Pixels(width, height)) {
                bitmap.close()
                return null
            }
            val canvas = Canvas(bitmap)
            try {
                // Mipmaps cost a third more on top of the unpacked picture, so only one shrunk to under half gets them.
                val smooth = width.toLong() * 2 < image.width
                canvas.drawImageRect(
                    image,
                    Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                    Rect.makeWH(width.toFloat(), height.toFloat()),
                    FilterMipmap(FilterMode.LINEAR, if (smooth) MipmapMode.LINEAR else MipmapMode.NONE),
                    null,
                    true,
                )
            } finally {
                canvas.close()
            }
            return bitmap
        }
    }
}

/**
 * A reader page cut into bands down its height, top first. Every band is [width] wide and the bands together are [height] tall.
 */
@Immutable
internal class PageBands(
    val width: Int,
    val height: Int,
    val bands: List<ImageBitmap>,
) {
    /** What the page takes in memory. */
    val bytes: Long get() = width.toLong() * height * BYTES_PER_PIXEL
}

private const val BYTES_PER_PIXEL = 4

/** A remote picture, drawn once it has loaded. Covers report their pixels to Inkstone's face finder. */
@Composable
internal fun RemoteImage(
    ref: ImageRef?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    blurred: Boolean = false,
) {
    val loader = koinInject<IosImageLoader>()
    BoxWithConstraints(modifier.clipToBounds()) {
        val side = longestSide(constraints.maxWidth, constraints.maxHeight)
        val bitmap by produceState<ImageBitmap?>(null, ref, side) {
            value = if (ref != null) loader.load(ref, side)?.takeIf { it.width > 0 && it.height > 0 } else null
        }
        val report = LocalCoverPixels.current
        LaunchedEffect(bitmap, report) { bitmap?.let { report?.invoke(it) } }
        bitmap?.let { picture ->
            Image(
                bitmap = picture,
                contentDescription = null,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.fillMaxSize().then(if (blurred) Modifier.blur(BLUR_RADIUS.dp) else Modifier),
            )
        }
    }
}

private const val FALLBACK_SIDE_PX = 1024
private const val MAX_SIDE_PX = 2048
private const val BLUR_RADIUS = 24

private fun longestSide(
    maxWidth: Int,
    maxHeight: Int,
): Int {
    fun bounded(side: Int) = if (side == Constraints.Infinity) FALLBACK_SIDE_PX else side.coerceAtMost(MAX_SIDE_PX)
    return maxOf(bounded(maxWidth), bounded(maxHeight)).coerceAtLeast(1)
}
