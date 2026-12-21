package app.inkstone.ios

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.images.ImageSizeBuckets
import moe.boundless.core.images.RequestHeaders
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import moe.boundless.core.model.reader.PageDecoding
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.koin.compose.koinInject
import kotlin.math.roundToInt
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import org.jetbrains.skia.Image as SkiaImage

/**
 * Covers and pages for the iPhone: fetched through the engine (its resolver adds a source's headers and saved session, its gateway
 * puts scrambled pages back in order), kept as files in Caches and decoded by Skia at about the size they are drawn. Pictures in
 * memory are capped by bytes, and one request serves everyone waiting for the same picture.
 */
internal class IosImageLoader(
    private val resolver: ImageRequestResolver,
    private val gateway: ImageDescrambleGateway,
    private val client: HttpClient,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val inFlight = HashMap<String, CompletableDeferred<ImageBitmap?>>()
    private val memory = LinkedHashMap<String, ImageBitmap>()
    private var memoryBytes = 0L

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
        val pending: CompletableDeferred<ImageBitmap?>
        val owner: Boolean
        lock.withLock {
            memory.remove(key)?.let { hit ->
                memory[key] = hit
                return hit
            }
            val running = inFlight[key]
            owner = running == null
            pending = running ?: CompletableDeferred<ImageBitmap?>().also { inFlight[key] = it }
        }
        if (owner) scope.launch { finish(key, pending, ref, longestSidePx, pageWidth) }
        return pending.await()
    }

    /** The bytes of a picture, from the disk cache or the network, for the reader's page sizes. */
    suspend fun bytes(ref: ImageRef): ByteArray? {
        localFile(ref.url)?.let { return withContext(Dispatchers.IO) { readOrNull(it) } }
        val file = IosPaths.images / fileName(ImageCacheKey.of(ref))
        withContext(Dispatchers.IO) { readOrNull(file) }?.let { return it }
        val fetched = fetch(ref) ?: return null
        withContext(Dispatchers.IO) { runCatching { fileSystem.write(file) { write(fetched) } } }
        return fetched
    }

    private suspend fun finish(
        key: String,
        pending: CompletableDeferred<ImageBitmap?>,
        ref: ImageRef,
        longestSidePx: Int,
        pageWidth: Boolean,
    ) {
        val result =
            try {
                bytes(ref)?.let { withContext(Dispatchers.Default) { decode(it, longestSidePx, pageWidth) } }
            } catch (e: CancellationException) {
                pending.cancel(e)
                lock.withLock { inFlight.remove(key) }
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                null
            }
        lock.withLock {
            inFlight.remove(key)
            if (result != null && !pageWidth) keep(key, result)
            if (result != null) decodedSinceCollect += sizeOf(result)
            if (decodedSinceCollect > COLLECT_AFTER_BYTES) {
                decodedSinceCollect = 0
                collectSoon()
            }
        }
        pending.complete(result)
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

    companion object {
        private const val FILE_PREFIX = "file://"
        private const val PAGE_SUFFIX = "@page"
        private const val MEMORY_BYTES = 96L * 1024 * 1024
        private const val BYTES_PER_PIXEL = 4

        /** The most one decoded reader page may take, about 1200 by 14000 pixels. */
        private const val PAGE_BYTES = 64L * 1024 * 1024

        /** The longest side Metal can draw as one picture. */
        private const val MAX_TEXTURE_SIDE = 16384

        private const val COLLECT_AFTER_BYTES = 192L * 1024 * 1024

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
                val bitmap = Bitmap()
                if (!bitmap.allocN32Pixels(width, height)) {
                    bitmap.close()
                    return null
                }
                val canvas = Canvas(bitmap)
                try {
                    val scaled = width != image.width || height != image.height
                    canvas.drawImageRect(
                        image,
                        Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                        Rect.makeWH(width.toFloat(), height.toFloat()),
                        FilterMipmap(FilterMode.LINEAR, if (scaled) MipmapMode.LINEAR else MipmapMode.NONE),
                        null,
                        true,
                    )
                } finally {
                    canvas.close()
                }
                bitmap.setImmutable()
                return bitmap.asComposeImageBitmap()
            } finally {
                image.close()
            }
        }
    }
}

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
            value = if (ref != null) loader.load(ref, side) else null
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
