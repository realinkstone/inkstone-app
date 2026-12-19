package moe.boundless.data.sources.images

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.webview.WebViewHostRegistry
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The cookies the web view holds for a picture's address, read when the picture is asked for ([ImageRequestResolver] only asks it
 * for a host its source may reach). A chapter asks for dozens of pictures at once, so an answer is kept for a moment for the
 * pictures in the same folder; the cookie of a site's own script lives only minutes, so it is never kept longer. A web view that does
 * not answer in time, or fails, counts as holding none. It never throws but cancellation.
 */
internal class LiveCookieReader(
    private val webView: WebViewHostRegistry,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private class Kept(
        val header: String?,
        val at: TimeMark,
    )

    private val kept = mutableMapOf<String, Kept>()
    private val lock = Mutex()

    /** The `Cookie` header for [url], or null when the web view holds none. */
    suspend fun headerFor(url: String): String? {
        val key = url.substringBeforeLast('/')
        lock.withLock { kept[key]?.takeIf { it.at.elapsedNow() < KEEP } }?.let { return it.header }
        val header =
            try {
                withTimeoutOrNull(WAIT_MILLIS.milliseconds) { ask(url) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                null
            }
        val answer = header?.takeIf { it.isNotBlank() }
        lock.withLock {
            kept.entries.removeAll { it.value.at.elapsedNow() >= KEEP }
            kept[key] = Kept(answer, clock.markNow())
        }
        return answer
    }

    private suspend fun ask(url: String): String? =
        suspendCancellableCoroutine { continuation ->
            val handle =
                webView.host.cookieHeaderFor(url) { header ->
                    if (continuation.isActive) continuation.resumeWith(Result.success(header))
                }
            continuation.invokeOnCancellation { handle.cancel() }
        }

    private companion object {
        val KEEP = 1500.milliseconds
        const val WAIT_MILLIS = 2000L
    }
}
