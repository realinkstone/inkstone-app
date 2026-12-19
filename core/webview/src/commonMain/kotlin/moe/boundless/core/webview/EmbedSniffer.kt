package moe.boundless.core.webview

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Cancellable
import kotlin.concurrent.Volatile

/** One run of the hidden web view: open [pageUrl] and wait for the page to ask for a media file. */
public data class SniffRequest(
    /** The player page to open. An http or https address. */
    val pageUrl: String,
    /** Sent as the Referer of the first request, or null for none. */
    val referer: String?,
    /** The web view's own agent, or the agent of the saved session for the page's origin. */
    val userAgent: String,
    /** The run ends in a failure after this long, never a hang. */
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    /**
     * The source's manifest `hosts`, with `*.` entries. A top level navigation may go only to a host that
     * [SniffGuards.pageAllowed] accepts for this set. Empty means every host is allowed.
     */
    val allowedHosts: Set<String>,
    /**
     * The page is shown to the viewer, who does on it what the app may not do for them (a picture check), and the run waits for
     * the media the page asks for afterwards. Nothing is started or clicked for them, and closing the page ends the run as
     * [SniffFailure.Cancelled]. A platform takes such a request only when its registry says [EmbedSnifferRegistry.assists].
     */
    val assisted: Boolean = false,
) {
    public companion object {
        public const val DEFAULT_TIMEOUT_MILLIS: Long = 15_000L

        /** How long a page shown to the viewer may stay open. */
        public const val ASSISTED_TIMEOUT_MILLIS: Long = 300_000L
    }
}

/** A media request the page made. */
public data class SniffedMedia(
    val url: String,
    /** The content type the response named or the web view guessed, or null when the extension decides. */
    val mimeType: String? = null,
    /** `name=value; name=value` the web view holds for the media's host, or null for none. */
    val cookieHeader: String? = null,
    /**
     * The address of the frame that asked for the media when that is not the page itself (a player in an iframe of another site),
     * or null. [SniffGuards.headersFor] sends that frame's origin as the Referer and Origin, because the media host answers the
     * frame, not the page around it.
     */
    val frameUrl: String? = null,
)

/** Why a run found nothing. */
public sealed interface SniffFailure {
    /** The page did not ask for media within the time. */
    public data object Timeout : SniffFailure

    /** The page loaded and settled without asking for media. */
    public data object NoStream : SniffFailure

    /** A guard stopped the run: a navigation to a host the source may not reach, a download, a custom scheme. */
    public data object Blocked : SniffFailure

    /** The page showed a security check at [origin] that only the viewer can finish. */
    public data class NeedsCheck(
        val origin: String,
    ) : SniffFailure

    /** Whoever asked stopped waiting. */
    public data object Cancelled : SniffFailure

    /** This device has no web view that can run it. */
    public data object Unsupported : SniffFailure
}

/** How a run ended. */
public sealed interface SniffResult {
    /** The media the page asked for, first request first. Never empty. */
    public data class Found(
        val media: List<SniffedMedia>,
    ) : SniffResult

    public data class Failed(
        val reason: SniffFailure,
    ) : SniffResult
}

/**
 * Opens a player page in a hidden web view and reports the media files it asks for. The platform implements it; the shared code
 * owns the request, the guards ([SniffGuards]) and the checks on the result. Cancelling the caller's coroutine stops the run.
 */
public interface EmbedSniffer {
    public suspend fun sniff(request: SniffRequest): SniffResult
}

/** The sniffer used until a platform installs one: every run fails as unsupported. */
public object NoEmbedSniffer : EmbedSniffer {
    override suspend fun sniff(request: SniffRequest): SniffResult = SniffResult.Failed(SniffFailure.Unsupported)
}

/**
 * Holds the installed [EmbedSniffer], like [WebViewHostRegistry] holds the host. The graph binds [EmbedSniffer] to this, so the
 * platform sets [sniffer] once at start up, or binds its own [EmbedSniffer] after the web view module instead.
 */
public class EmbedSnifferRegistry : EmbedSniffer {
    @Volatile
    public var sniffer: EmbedSniffer = NoEmbedSniffer

    /**
     * Whether the installed sniffer shows a page to the viewer for a request with [SniffRequest.assisted]. False until the platform
     * says so: a page that needs the viewer is then not offered at all, since a hidden run of it can never end well.
     */
    @Volatile
    public var assists: Boolean = false

    override suspend fun sniff(request: SniffRequest): SniffResult = sniffer.sniff(request)
}

/** Receives the end of one sniff, once, on any thread. */
public fun interface SniffCompletion {
    public fun onResult(result: SniffResult)
}

/**
 * What a platform that cannot implement a suspend function implements instead (Swift): the run as a callback with a handle.
 * [CallbackEmbedSniffer] turns it into an [EmbedSniffer].
 */
public interface EmbedSnifferCallback {
    /**
     * Starts the run for [request] and calls [completion] once with [SniffResult.Found] (the media, first request first) or
     * [SniffResult.Failed], unless the returned handle is cancelled first. It returns at once and works elsewhere. Cancelling means
     * nobody waits any more: stop and tear the web view down; a [completion] that still arrives is ignored.
     */
    public fun sniff(
        request: SniffRequest,
        completion: SniffCompletion,
    ): Cancellable
}

/**
 * The [EmbedSniffer] over an [EmbedSnifferCallback]. A second answer finds the result set and changes nothing. Cancelling the
 * coroutine (the viewer cancelled, or the time ran out) cancels the callback's handle so the web view goes away. A callback that
 * throws is a run this device cannot do.
 */
public class CallbackEmbedSniffer(
    private val target: EmbedSnifferCallback,
) : EmbedSniffer {
    override suspend fun sniff(request: SniffRequest): SniffResult {
        val finished = CompletableDeferred<SniffResult>()
        val handle =
            try {
                target.sniff(request) { finished.complete(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                return SniffResult.Failed(SniffFailure.Unsupported)
            }
        return try {
            finished.await()
        } catch (cancelled: CancellationException) {
            handle.cancel()
            throw cancelled
        }
    }
}
