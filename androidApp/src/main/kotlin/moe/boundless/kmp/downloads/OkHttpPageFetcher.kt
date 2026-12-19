package moe.boundless.kmp.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRequest
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.kmp.ui.images.networkHeaders
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration

/**
 * The page fetcher of Android: OkHttp streams the body to the file in 8 KB steps, so a page never sits in the heap whole (ADR 0008).
 * The headers are the resolver's (the source's own, the saved security check's cookies and user agent), cleaned of the ones OkHttp
 * would refuse. Cancelling the caller cancels the call, and a partly written file is removed.
 */
internal class OkHttpPageFetcher(
    private val client: OkHttpClient,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : PageFetcher {
    override suspend fun fetch(
        request: ImageRequest,
        target: Path,
        timeout: Duration,
    ): PageFetch {
        val http = requestOf(request) ?: return PageFetch.Failed("The page address is not valid.")
        val call =
            client
                .newBuilder()
                .callTimeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                .build()
                .newCall(http)
        return try {
            call.await().use { response -> save(response, target, request.descramble) }
        } catch (e: CancellationException) {
            fileSystem.delete(target, mustExist = false)
            throw e
        } catch (e: IOException) {
            fileSystem.delete(target, mustExist = false)
            PageFetch.Failed(e.message ?: "The connection failed.")
        } catch (e: IllegalArgumentException) {
            fileSystem.delete(target, mustExist = false)
            PageFetch.Failed(e.message ?: "The page address is not valid.")
        }
    }

    private suspend fun save(
        response: Response,
        target: Path,
        descramble: Boolean,
    ): PageFetch {
        if (!response.isSuccessful) return PageFetch.Status(response.code, response.header("Retry-After"))
        val body = response.body ?: return PageFetch.Failed("The server sent no picture.")
        return withContext(Dispatchers.IO) {
            var total = 0L
            val buffer = okio.Buffer()
            // A failed read is the link's; a failed write or close is the device's (no free space, a folder gone), which the engine
            // must not retry as a network fault.
            val sink =
                try {
                    fileSystem.sink(target).buffer()
                } catch (e: IOException) {
                    return@withContext notSaved(target, e)
                }
            try {
                val source = body.source()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer, CHUNK)
                    if (read < 0L) break
                    try {
                        sink.write(buffer, read)
                    } catch (e: IOException) {
                        return@withContext notSaved(target, e)
                    }
                    total += read
                }
                try {
                    sink.close()
                } catch (e: IOException) {
                    return@withContext notSaved(target, e)
                }
            } finally {
                runCatching { sink.close() }
            }
            // The response's headers are only read for a page that has to be descrambled: the seed is in them.
            PageFetch.Saved(total, if (descramble) response.headers.toMultimap().mapValues { it.value.joinToString(", ") } else emptyMap())
        }
    }

    private fun notSaved(
        target: Path,
        cause: IOException,
    ): PageFetch {
        fileSystem.delete(target, mustExist = false)
        return PageFetch.NotSaved(cause.message ?: "The page could not be saved.")
    }

    private fun requestOf(request: ImageRequest): Request? =
        try {
            Request
                .Builder()
                .url(request.url)
                .apply { networkHeaders(request).forEach { (name, value) -> header(name, value) } }
                .build()
        } catch (e: IllegalArgumentException) {
            null
        }

    private suspend fun Call.await(): Response =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            enqueue(
                object : Callback {
                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        continuation.resume(response)
                    }

                    override fun onFailure(
                        call: Call,
                        e: java.io.IOException,
                    ) {
                        continuation.resumeWithException(e)
                    }
                },
            )
        }

    private companion object {
        const val CHUNK = 8L * 1024
    }
}
