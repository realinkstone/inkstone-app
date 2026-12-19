package moe.boundless.desktop.images

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.await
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
import moe.boundless.desktop.platform.DesktopHttp
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.time.Duration
import java.util.HexFormat
import kotlin.math.roundToInt

/**
 * Loads the pictures of the desktop app: a cover, a source's icon and, later, the pages of a chapter. The same steps as the other
 * platforms' loaders (ADR 0011): ask the resolver what to send, fetch the bytes, put a scrambled body back in order through the
 * gateway, decode, and keep the result in a memory cache sized by what the screen draws and a disk cache of the bytes.
 *
 * A picture asked for twice at once is fetched once. A picture that cannot be fetched or decoded is `null`, so a view shows its
 * placeholder and never an error.
 */
internal class DesktopImageLoader(
    private val resolver: ImageRequestResolver,
    private val gateway: ImageDescrambleGateway,
    private val cacheDirectory: Path,
    private val client: HttpClient = DesktopHttp.client(),
    private val memoryBudgetBytes: Long = DEFAULT_MEMORY_BYTES,
    private val diskBudgetBytes: Long = DEFAULT_DISK_BYTES,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val inFlight = HashMap<String, CompletableDeferred<ImageBitmap?>>()

    // Least recently used first. Only touched under [lock].
    private val memory = LinkedHashMap<String, ImageBitmap>(INITIAL_CAPACITY, LOAD_FACTOR, true)
    private var memoryBytes = 0L
    private var writtenSinceTrim = 0L

    /**
     * The picture of [ref] decoded to about [longestSidePx], the longest side the view draws, or null. A bigger source is scaled
     * down to the next size bucket, so a grid of covers holds tiles and not posters.
     */
    suspend fun load(
        ref: ImageRef,
        longestSidePx: Int,
    ): ImageBitmap? {
        val key = ImageCacheKey.sized(ImageCacheKey.of(ref), longestSidePx)
        val pending: CompletableDeferred<ImageBitmap?>
        val owner: Boolean
        lock.withLock {
            memory[key]?.let { return it }
            val running = inFlight[key]
            owner = running == null
            pending = running ?: CompletableDeferred<ImageBitmap?>().also { inFlight[key] = it }
        }
        if (owner) scope.launch { finish(key, pending, ref, longestSidePx) }
        return pending.await()
    }

    /** Empties the memory cache, as the app does when the OS says memory is short. The disk cache stays. */
    suspend fun trimMemory() =
        lock.withLock {
            memory.clear()
            memoryBytes = 0
        }

    /** Stops the loader's work. Pictures already asked for complete as null. */
    fun close() = scope.cancel()

    private suspend fun finish(
        key: String,
        pending: CompletableDeferred<ImageBitmap?>,
        ref: ImageRef,
        longestSidePx: Int,
    ) {
        val result =
            try {
                produce(ref, longestSidePx)
            } catch (e: CancellationException) {
                pending.cancel(e)
                lock.withLock { inFlight.remove(key) }
                throw e
            } catch (e: Exception) {
                // A decoder or a client that fails in a way nobody planned still ends as a placeholder.
                null
            }
        lock.withLock {
            inFlight.remove(key)
            if (result != null) remember(key, result)
        }
        pending.complete(result)
    }

    private suspend fun produce(
        ref: ImageRef,
        longestSidePx: Int,
    ): ImageBitmap? {
        // A picture that is already a file here (an imported cover, a downloaded page) is read where it lies.
        LocalImageFiles.fileOf(ref.url)?.let { file ->
            val saved = withContext(Dispatchers.IO) { LocalImageFiles.read(file) } ?: return null
            return withContext(Dispatchers.Default) { decode(saved, longestSidePx) }
        }
        val diskFile = cacheDirectory.resolve(fileNameOf(ImageCacheKey.of(ref)))
        readDisk(diskFile)?.let { saved ->
            withContext(Dispatchers.Default) { decode(saved, longestSidePx) }?.let { return it }
            // A kept file that does not decode (a challenge page saved as a cover) is dropped and fetched again.
            withContext(Dispatchers.IO) { runCatching { Files.deleteIfExists(diskFile) } }
        }
        val bytes = fetch(ref) ?: return null
        val bitmap = withContext(Dispatchers.Default) { decode(bytes, longestSidePx) } ?: return null
        // Only what decodes is kept.
        writeDisk(diskFile, bytes)
        return bitmap
    }

    private suspend fun fetch(ref: ImageRef): ByteArray? {
        val request = resolver.resolve(ref)
        val http = DesktopHttp.requestOf(request, REQUEST_TIMEOUT) ?: return null
        val response =
            try {
                client.sendAsync(http, HttpResponse.BodyHandlers.ofByteArray()).await()
            } catch (e: IOException) {
                return null
            } catch (e: IllegalArgumentException) {
                return null
            }
        if (response.statusCode() !in SUCCESS) return null
        var bytes = response.body()
        if (request.descramble) {
            bytes =
                when (val put = gateway.descramble(bytes, RequestHeaders.ofResponse(response.headers().map()), request.recipe)) {
                    is Outcome.Success -> put.value
                    is Outcome.Failure -> return null
                }
        }
        return bytes
    }

    private suspend fun readDisk(file: Path): ByteArray? =
        withContext(Dispatchers.IO) {
            try {
                if (Files.isRegularFile(file)) {
                    Files.readAllBytes(file).also { Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis())) }
                } else {
                    null
                }
            } catch (e: IOException) {
                null
            }
        }

    private suspend fun writeDisk(
        file: Path,
        bytes: ByteArray,
    ) {
        withContext(Dispatchers.IO) {
            try {
                Files.createDirectories(file.parent)
                val temporary = file.resolveSibling("${file.fileName}.tmp")
                Files.write(temporary, bytes)
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
                lock.withLock { writtenSinceTrim += bytes.size }
            } catch (e: IOException) {
                // A full disk or a locked folder only costs the next fetch.
            }
        }
        val due = lock.withLock { (writtenSinceTrim >= diskBudgetBytes / TRIM_EVERY_DIVISOR).also { if (it) writtenSinceTrim = 0 } }
        if (due) withContext(Dispatchers.IO) { trimDisk() }
    }

    // Deletes the least recently used files until the folder is at four fifths of its budget.
    private fun trimDisk() {
        try {
            val files = Files.list(cacheDirectory).use { stream -> stream.filter { Files.isRegularFile(it) }.toList() }
            var total = files.sumOf { Files.size(it) }
            if (total <= diskBudgetBytes) return
            val target = diskBudgetBytes / 5 * 4
            for (file in files.sortedBy { Files.getLastModifiedTime(it).toMillis() }) {
                if (total <= target) break
                val size = Files.size(file)
                if (Files.deleteIfExists(file)) total -= size
            }
        } catch (e: IOException) {
            // The next write tries again.
        }
    }

    private fun remember(
        key: String,
        bitmap: ImageBitmap,
    ) {
        memory.put(key, bitmap)?.let { memoryBytes -= bytesOf(it) }
        memoryBytes += bytesOf(bitmap)
        val iterator = memory.entries.iterator()
        while (memoryBytes > memoryBudgetBytes && iterator.hasNext() && memory.size > 1) {
            val eldest = iterator.next()
            memoryBytes -= bytesOf(eldest.value)
            iterator.remove()
        }
    }

    private fun bytesOf(bitmap: ImageBitmap): Long = bitmap.width.toLong() * bitmap.height * BYTES_PER_PIXEL

    internal companion object {
        const val DEFAULT_MEMORY_BYTES: Long = 192L * 1024 * 1024
        const val DEFAULT_DISK_BYTES: Long = 512L * 1024 * 1024
        private const val BYTES_PER_PIXEL = 4
        private const val INITIAL_CAPACITY = 64
        private const val LOAD_FACTOR = 0.75f
        private const val TRIM_EVERY_DIVISOR = 8
        private val SUCCESS = 200..299
        private val REQUEST_TIMEOUT: Duration = Duration.ofSeconds(30)

        /** The file a picture's bytes are kept in: the hash of its cache key, so the name is safe on every file system. */
        fun fileNameOf(key: String): String = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.encodeToByteArray()))

        /**
         * Decodes [bytes] and, when the picture is more than half as big again as the bucket of [longestSidePx], draws it down to
         * that bucket with mipmapped sampling. Null for bytes no codec reads.
         */
        fun decode(
            bytes: ByteArray,
            longestSidePx: Int,
        ): ImageBitmap? {
            val image =
                try {
                    Image.makeFromEncoded(bytes)
                } catch (e: IllegalArgumentException) {
                    return null
                }
            val bucket = ImageSizeBuckets.bucketFor(longestSidePx)
            val longest = maxOf(image.width, image.height)
            if (longest <= bucket + bucket / 2) return image.toComposeImageBitmap()
            val scale = bucket.toDouble() / longest
            val width = maxOf(1, (image.width * scale).roundToInt())
            val height = maxOf(1, (image.height * scale).roundToInt())
            val surface = Surface.makeRasterN32Premul(width, height)
            surface.canvas.drawImageRect(
                image,
                Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
                Rect.makeWH(width.toFloat(), height.toFloat()),
                FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR),
                null,
                true,
            )
            return surface.makeImageSnapshot().toComposeImageBitmap()
        }
    }
}
