package moe.boundless.data.downloads

import moe.boundless.core.images.ImageRequest
import okio.Path
import kotlin.time.Duration

/** How one page request ended. */
public sealed interface PageFetch {
    /**
     * The body is at the target, [bytes] long. [headers] are the response's, read only when the request asked to be descrambled
     * (`ImageRequest.descramble`), since the descrambler needs them; otherwise empty.
     */
    public data class Saved(
        val bytes: Long,
        val headers: Map<String, String> = emptyMap(),
    ) : PageFetch

    /** The server answered with a status other than success. [retryAfter] is the header as sent, or null. */
    public data class Status(
        val code: Int,
        val retryAfter: String?,
    ) : PageFetch

    /** No response came: offline, DNS, TLS or a timeout. */
    public data class Failed(
        val message: String,
    ) : PageFetch

    /** The body came but could not be kept: no free space, or the folder went away. Waiting for a better link does not fix it. */
    public data class NotSaved(
        val message: String,
    ) : PageFetch
}

/**
 * The platform's way of getting one page to a file. The bytes stream to [Path] without passing through Kotlin (ADR 0008), the
 * request carries the headers and the saved session of the source's site, and nothing throws but cancellation. A scrambled page is
 * saved as the source sent it and put back in order when it is drawn.
 */
public interface PageFetcher {
    /** Fetches [request] to [target], failing after [timeout] with no response. */
    public suspend fun fetch(
        request: ImageRequest,
        target: Path,
        timeout: Duration,
    ): PageFetch
}
