package moe.boundless.desktop.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.images.RequestHeaders
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopHttp
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.time.Duration

/**
 * The bytes of the pages of a chapter, in the reader's own folder on disk. The reader needs more room than the covers (a 200 page
 * chapter is 200 to 600 MB), so it does not share the folder of the picture loader: the limit is the Reading Cache setting.
 *
 * A page is asked for by what the reader holds ([ImageRef]): a downloaded page is a file and is read as it is, a scrambled one is put
 * back in order by the gateway before it is kept, so the file on disk is always a plain picture. A page asked for twice at once is
 * fetched once, and the fetch goes on if every asker leaves, so a page warmed for Cache Ahead is on disk when the reader reaches it.
 * Bytes are read in chunks so the page can show how far it has got.
 */
internal class ReaderPageFiles(
    private val resolver: ImageRequestResolver,
    private val gateway: ImageDescrambleGateway,
    private val directory: Path,
    private val limitBytes: suspend () -> Long = { DEFAULT_LIMIT_BYTES },
    private val client: HttpClient = DesktopHttp.client(),
) {
    private class Fetch(
        val result: CompletableDeferred<ByteArray>,
        val progress: MutableStateFlow<PageFetchProgress>,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val inFlight = HashMap<String, Fetch>()

    // A fetch goes on after its asker has left, so a quick scrub down a long chapter started one for every page passed, each with
    // its whole body in memory. They take turns.
    private val turns = Semaphore(FETCHES_AT_ONCE)
    private var writtenSinceTrim = 0L

    /**
     * The picture bytes of [ref]. [onProgress] hears how far a fetch that is running has got. A failure is thrown as the exception the
     * fetch met; a cancellation of the caller leaves the fetch running.
     */
    suspend fun bytes(
        ref: ImageRef,
        onProgress: (PageFetchProgress) -> Unit = {},
    ): ByteArray {
        filePathOf(ref)?.let { path -> return readFile(path) }
        val file = fileOf(ref)
        readDisk(file)?.let { return it }
        val key = ImageCacheKey.of(ref)
        val fetch: Fetch
        val owner: Boolean
        lock.withLock {
            val running = inFlight[key]
            owner = running == null
            fetch = running ?: Fetch(CompletableDeferred(), MutableStateFlow(PageFetchProgress(0, null))).also { inFlight[key] = it }
        }
        if (owner) scope.launch { fetchInto(key, fetch, ref, file) }
        return coroutineScope {
            val watching = launch { fetch.progress.collect(onProgress) }
            try {
                fetch.result.await()
            } finally {
                watching.cancel()
            }
        }
    }

    /** Fetches [ref] to disk without keeping the bytes. A page that is a file, or is on disk already, costs nothing. */
    suspend fun warm(ref: ImageRef): Outcome<Unit> {
        if (filePathOf(ref) != null || Files.isRegularFile(fileOf(ref))) return Outcome.Success(Unit)
        return try {
            bytes(ref)
            Outcome.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Outcome.Failure(failureOf(e))
        }
    }

    /** Forgets what is kept for [ref], so the next ask fetches it again (Retry). */
    suspend fun evict(ref: ImageRef) {
        withContext(Dispatchers.IO) { runCatching { Files.deleteIfExists(fileOf(ref)) } }
    }

    /** The file the bytes of [ref] are kept in, whether or not it exists yet. */
    fun fileOf(ref: ImageRef): Path = directory.resolve(DesktopImageLoader.fileNameOf(ImageCacheKey.of(ref)))

    /** The bytes of [ref] only if they are on this machine already: a downloaded page or a page that was read before. */
    suspend fun cachedBytes(ref: ImageRef): ByteArray? {
        filePathOf(ref)?.let { path -> return runCatching { readFile(path) }.getOrNull() }
        return readDisk(fileOf(ref))
    }

    /** Stops the fetches that are running. */
    fun close() = scope.cancel()

    private suspend fun fetchInto(
        key: String,
        fetch: Fetch,
        ref: ImageRef,
        file: Path,
    ) {
        try {
            val bytes = turns.withPermit { download(ref, fetch.progress) }
            writeDisk(file, bytes)
            fetch.result.complete(bytes)
        } catch (e: CancellationException) {
            fetch.result.cancel(e)
            throw e
        } catch (e: IOException) {
            fetch.result.completeExceptionally(e)
        } catch (e: IllegalArgumentException) {
            fetch.result.completeExceptionally(IOException("The page address is not usable.", e))
        } catch (e: Exception) {
            // Anything else still ends the fetch, so the page shows Retry and not a spinner that never stops.
            fetch.result.completeExceptionally(IOException(e.message ?: "The page could not be loaded.", e))
        } catch (e: OutOfMemoryError) {
            fetch.result.completeExceptionally(IOException("The page is too large for the memory left.", e))
        } finally {
            lock.withLock { inFlight.remove(key) }
        }
    }

    private suspend fun download(
        ref: ImageRef,
        progress: MutableStateFlow<PageFetchProgress>,
    ): ByteArray {
        val request = resolver.resolve(ref)
        val http = DesktopHttp.requestOf(request, REQUEST_TIMEOUT) ?: throw IOException("The page address is not usable.")
        val response = client.sendAsync(http, HttpResponse.BodyHandlers.ofInputStream()).await()
        val status = response.statusCode()
        if (status !in SUCCESS) {
            response.body().close()
            throw PageHttpException(status)
        }
        val total = response.headers().firstValueAsLong("content-length").let { if (it.isPresent) it.asLong else null }
        var bytes =
            withContext(Dispatchers.IO) {
                response.body().use { input ->
                    val out = ByteArrayOutputStream(total?.coerceIn(MIN_BUFFER, MAX_BUFFER)?.toInt() ?: MIN_BUFFER.toInt())
                    val chunk = ByteArray(CHUNK)
                    var loaded = 0L
                    var reported = 0L
                    while (true) {
                        val read = input.read(chunk)
                        if (read < 0) break
                        out.write(chunk, 0, read)
                        loaded += read
                        if (loaded > MAX_PAGE_FILE_BYTES) throw IOException("The page is larger than a page can be.")
                        if (loaded - reported >= REPORT_EVERY) {
                            reported = loaded
                            progress.value = PageFetchProgress(loaded, total)
                        }
                    }
                    progress.value = PageFetchProgress(loaded, total ?: loaded)
                    out.toByteArray()
                }
            }
        if (request.descramble) {
            bytes =
                when (val put = gateway.descramble(bytes, RequestHeaders.ofResponse(response.headers().map()), request.recipe)) {
                    is Outcome.Success -> put.value
                    is Outcome.Failure -> throw IOException(put.error.message)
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

    private suspend fun readFile(path: Path): ByteArray = withContext(Dispatchers.IO) { Files.readAllBytes(path) }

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
            } catch (e: IOException) {
                // A full disk or a locked folder only costs the next fetch.
                return@withContext
            }
        }
        val limit = limitBytes()
        val due =
            lock.withLock {
                writtenSinceTrim += bytes.size
                (writtenSinceTrim >= limit / TRIM_EVERY_DIVISOR).also { if (it) writtenSinceTrim = 0 }
            }
        if (due) withContext(Dispatchers.IO) { trim(limit) }
    }

    // Deletes the least recently used files until the folder is at four fifths of its limit.
    private fun trim(limit: Long) {
        try {
            val files = Files.list(directory).use { stream -> stream.filter { Files.isRegularFile(it) }.toList() }
            var total = files.sumOf { Files.size(it) }
            if (total <= limit) return
            val target = limit / 5 * 4
            for (file in files.sortedBy { Files.getLastModifiedTime(it).toMillis() }) {
                if (total <= target) break
                val size = Files.size(file)
                if (Files.deleteIfExists(file)) total -= size
            }
        } catch (e: IOException) {
            // The next write tries again.
        }
    }

    internal companion object {
        const val DEFAULT_LIMIT_BYTES: Long = 1_000_000_000L
        private const val FILE_PREFIX = "file://"
        private const val CHUNK = 64 * 1024
        private const val REPORT_EVERY = 32 * 1024L
        private const val MIN_BUFFER = 64 * 1024L
        private const val MAX_BUFFER = 32L * 1024 * 1024
        private const val TRIM_EVERY_DIVISOR = 8
        private const val FETCHES_AT_ONCE = 8

        /** The most one page's file may be. A body past this is not a page, and it would be held whole in memory. */
        private const val MAX_PAGE_FILE_BYTES = 64L * 1024 * 1024
        private val SUCCESS = 200..299
        private val REQUEST_TIMEOUT: Duration = Duration.ofSeconds(30)

        /** The path of a downloaded page (`file://` and then the path as the download store wrote it), or null for any other address. */
        fun filePathOf(ref: ImageRef): Path? =
            if (ref.url.startsWith(FILE_PREFIX)) {
                runCatching { Path.of(ref.url.removePrefix(FILE_PREFIX)) }.getOrNull()
            } else {
                null
            }

        private fun failureOf(error: IOException): AppError =
            if (error is PageHttpException) {
                AppError.Http(error.status, error.message ?: "The page could not be fetched.")
            } else {
                AppError.Network(error.message ?: "The page could not be fetched.")
            }
    }
}
