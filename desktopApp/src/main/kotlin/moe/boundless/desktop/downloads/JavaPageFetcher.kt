package moe.boundless.desktop.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.RequestHeaders
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.desktop.platform.DesktopHttp
import okio.Path
import java.io.IOException
import java.net.http.HttpClient
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import kotlin.time.Duration
import kotlin.time.toJavaDuration

/**
 * The page fetcher of the desktop app: the JDK client streams the body to the file in 8 KB steps, so a page never sits in the heap
 * whole (ADR 0008). The headers are the resolver's, cleaned of the ones the client would refuse. Cancelling the caller cancels the
 * request, and a partly written file is removed.
 */
internal class JavaPageFetcher(
    private val client: HttpClient = DesktopHttp.client(),
) : PageFetcher {
    override suspend fun fetch(
        request: ImageRequest,
        target: Path,
        timeout: Duration,
    ): PageFetch {
        val http = DesktopHttp.requestOf(request, timeout.toJavaDuration()) ?: return PageFetch.Failed("The page address is not valid.")
        val file =
            java.nio.file.Path
                .of(target.toString())
        return try {
            val response = client.sendAsync(http, HttpResponse.BodyHandlers.ofInputStream()).await()
            response.body().use { body ->
                if (response.statusCode() !in SUCCESS) {
                    PageFetch.Status(response.statusCode(), response.headers().firstValue("Retry-After").orElse(null))
                } else {
                    save(body, file, if (request.descramble) RequestHeaders.ofResponse(response.headers().map()) else emptyMap())
                }
            }
        } catch (e: CancellationException) {
            Files.deleteIfExists(file)
            throw e
        } catch (e: IOException) {
            Files.deleteIfExists(file)
            PageFetch.Failed(e.message ?: "The connection failed.")
        } catch (e: InterruptedException) {
            Files.deleteIfExists(file)
            throw CancellationException("Interrupted").also { it.initCause(e) }
        }
    }

    private suspend fun save(
        body: java.io.InputStream,
        file: java.nio.file.Path,
        headers: Map<String, String>,
    ): PageFetch =
        withContext(Dispatchers.IO) {
            file.parent?.let { Files.createDirectories(it) }
            var total = 0L
            val chunk = ByteArray(CHUNK)
            try {
                val options = arrayOf(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
                Files.newOutputStream(file, *options).use { out ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = body.read(chunk)
                        if (read < 0) break
                        try {
                            out.write(chunk, 0, read)
                        } catch (e: IOException) {
                            throw NotSavedException(e)
                        }
                        total += read
                    }
                }
            } catch (e: NotSavedException) {
                Files.deleteIfExists(file)
                return@withContext PageFetch.NotSaved(e.cause?.message ?: "The page could not be saved.")
            } catch (e: IOException) {
                Files.deleteIfExists(file)
                return@withContext PageFetch.Failed(e.message ?: "The page could not be saved.")
            }
            PageFetch.Saved(total, headers)
        }

    // A write that failed, told apart from a read that failed, which is the link's.
    private class NotSavedException(
        cause: IOException,
    ) : IOException(cause)

    private companion object {
        const val CHUNK = 8 * 1024
        val SUCCESS = 200..299
    }
}
