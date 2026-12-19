package moe.boundless.data.sources.embed

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.WebUrl
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.EmbedSniffer
import moe.boundless.core.webview.SniffFailure
import moe.boundless.core.webview.SniffGuards
import moe.boundless.core.webview.SniffRequest
import moe.boundless.core.webview.SniffResult
import moe.boundless.core.webview.SniffedMedia
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.hostNotAllowedMessage
import moe.boundless.data.sources.engine.verifiedChallengeOrigin
import moe.boundless.data.sources.webview.challenge.ChallengedPages
import moe.boundless.data.sources.webview.challenge.challengedPageAddress
import kotlin.time.Clock
import kotlin.time.Instant

/** Opens a pending stream (a player page) of the source [sourceId] into the streams it leads to. */
internal fun interface EmbedOpener {
    suspend fun open(
        sourceId: String,
        pending: VideoStream,
    ): Outcome<List<VideoStream>>

    companion object {
        /** Opens nothing: every page fails as one this device cannot open. */
        val None: EmbedOpener = EmbedOpener { _, _ -> Outcome.Failure(AppError.Source(CANNOT_OPEN)) }
    }
}

private const val CANNOT_OPEN = "This device cannot open that player."

/**
 * What the opener does when a player page gave no stream in time or settled without one: it runs the page once more, after a pause,
 * and tells the second answer. A player page often misses once and then answers (in the Mac sweeps of 2026-11-19 and 20 the next
 * lookup on the same host found its stream 18 of 49 times after a miss), and VaPlayer refuses a new page for about 20 s after it
 * served one (a lookup that started under 10 s after a success never found a stream, one 20 to 30 s after did 7 of 8 times), so the
 * pause is the time left of [coolDownMillis] since that host's last success, else [pauseMillis]. The second run waits only
 * [retryTimeoutMillis]: a page that answers does so within seconds. Blocked, needs-a-check, unsupported and cancelled ends are never
 * run again, nor is a page the viewer opens themselves.
 */
internal class SniffRetry(
    val pauseMillis: Long,
    val coolDownMillis: Long,
    val retryTimeoutMillis: Long,
) {
    companion object {
        val Standard = SniffRetry(pauseMillis = 2_000L, coolDownMillis = 25_000L, retryTimeoutMillis = 10_000L)
    }
}

// A sniffer stops itself at the request's time; this much longer, the engine stops waiting for one that never answers.
private const val GRACE_MILLIS = 5_000L
private const val MAX_STREAMS = 3
private const val MILLIS_PER_SECOND = 1_000L
private const val DECIMAL_STEP = 100L
private const val MAX_SHOWN = 120

/**
 * Opens a pending stream: the known resolvers first (a page the lookup could not resolve may work now), then the web view
 * [sniffer]. The page's host must pass the source's [hostPolicy] before anything runs. [agentFor] gives the user agent to browse as
 * for a page origin: the saved session's when a check was cleared there, else the web view's own.
 *
 * Every failure is one Warning tagged with the source: the page's host and path (never the query), the reason and how long it took.
 * Cancelling the caller cancels the sniffer.
 */
internal class SniffingEmbedOpener(
    private val resolve: EmbedStreams,
    private val sniffer: EmbedSniffer,
    private val hostPolicy: HostPolicy,
    private val agentFor: suspend (origin: String) -> String,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    /** The second run after a miss, or null for none. */
    private val retry: SniffRetry? = SniffRetry.Standard,
    /** Where a check met on a page is noted, so the Verify button opens that page and not the site's root. Null for nowhere. */
    private val challengedPages: ChallengedPages? = null,
) : EmbedOpener {
    /** When each page host last gave a stream, for the pause before a second run. */
    private val lastFound = HashMap<String, Instant>()
    private val lastFoundLock = Mutex()

    override suspend fun open(
        sourceId: String,
        pending: VideoStream,
    ): Outcome<List<VideoStream>> {
        val run = Run(sourceId, pending, clock.now(), currentEmbedTrace())
        val page = parseWebUrl(pending.url) ?: return run.failed("Invalid", NOT_WEB)
        refusal(sourceId, pending.url, page)?.let { return run.failed("Refused", it) }
        // The resolver that named this page has said all it can: only the viewer opens it, on the page, in front of them.
        if (pending.needsViewer) return sniff(run, page, assisted = true)
        val known = resolve.resolve(sourceId, entryOf(pending))
        if (known is EmbedResult.Streams) return Outcome.Success(known.streams)
        if (known is EmbedResult.Skipped && !mayBeSniffed(known.error)) return run.failed("Resolver", known.error)
        return sniff(run, page)
    }

    /** One call to [open]: what the log line needs to say when it fails. */
    private inner class Run(
        val sourceId: String,
        val pending: VideoStream,
        val started: Instant,
        val trace: EmbedTrace?,
    ) {
        /** Notes how this open ended in the sweep's trace, if there is one. The resolver's own attempt is noted by the resolver. */
        fun note(
            via: String,
            outcome: String,
            urls: List<String> = emptyList(),
        ) {
            val millis = (clock.now() - started).inWholeMilliseconds.coerceAtLeast(0)
            val host = parseWebUrl(pending.url)?.host ?: pending.url.substringAfter("://").substringBefore('/')
            trace?.note(EmbedTraceEntry(host, pending.label, pending.server, via, outcome, millis, urls))
        }

        fun failed(
            reason: String,
            error: AppError,
        ): Outcome.Failure {
            when (reason) {
                "Invalid" -> note("none", "unsupported")
                "Refused" -> note("none", "blocked")
                "Timeout" -> note("sniffer", "timeout")
                "NoStream", "Error" -> note("sniffer", "no-stream")
                "Blocked" -> note("sniffer", "blocked")
                "Unsupported" -> note("sniffer", "unsupported")
                "NeedsCheck" -> note("sniffer", "needs-check")
            }
            val millis = (clock.now() - started).inWholeMilliseconds.coerceAtLeast(0)
            val took = "${millis / MILLIS_PER_SECOND}.${millis % MILLIS_PER_SECOND / DECIMAL_STEP}s"
            val where = pageLabel(pending.url)
            errorLog.record("Extension \"$sourceId\".openEmbed: $where: $reason after $took", LogLevel.Warning, source = sourceId)
            return Outcome.Failure(error)
        }
    }

    private suspend fun refusal(
        sourceId: String,
        url: String,
        page: WebUrl,
    ): AppError? {
        if (SniffGuards.isPageDenied(page.host)) return AppError.Source("The player at ${page.host} is no longer available.")
        return when (val access = hostPolicy.checkAddress(sourceId, url)) {
            is AddressAccess.Allowed -> null
            AddressAccess.NotHttp -> NOT_WEB
            is AddressAccess.NotAllowed -> AppError.Blocked(hostNotAllowedMessage(access.url.host))
            is AddressAccess.NotInstalled -> AppError.NotFound("$sourceId is no longer available.")
        }
    }

    // A resolver that could not read its page leaves the sniffer a try. A check, a network failure or a refusal would repeat.
    private fun mayBeSniffed(error: AppError): Boolean = error is AppError.Source || error is AppError.Parse

    private suspend fun sniff(
        run: Run,
        page: WebUrl,
        assisted: Boolean = false,
    ): Outcome<List<VideoStream>> {
        val pending = run.pending
        val patterns =
            hostPolicy.sniffPatterns(run.sourceId)
                ?: return run.failed("Refused", AppError.Blocked("The allowed hosts of this source could not be read."))
        val agent = agentFor(page.origin)
        val request =
            SniffRequest(
                pageUrl = pending.url,
                referer = referer(pending.headers),
                userAgent = agent,
                timeoutMillis = if (assisted) SniffRequest.ASSISTED_TIMEOUT_MILLIS else SniffRequest.DEFAULT_TIMEOUT_MILLIS,
                allowedHosts = patterns,
                assisted = assisted,
            )
        var result =
            try {
                runOnce(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                return run.failed("Error", couldNotOpen(page, failure))
            }
        val again = retry
        if (again != null && !assisted && result.isMiss()) {
            run.note("sniffer", if ((result as SniffResult.Failed).reason == SniffFailure.Timeout) "timeout" else "no-stream")
            delay(pauseBeforeSecondRun(page.host, again))
            result =
                try {
                    runOnce(request.copy(timeoutMillis = again.retryTimeoutMillis))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (
                    @Suppress("TooGenericExceptionCaught") failure: Exception,
                ) {
                    return run.failed("Error", couldNotOpen(page, failure))
                }
        }
        if (result is SniffResult.Found) lastFoundLock.withLock { lastFound[page.host] = clock.now() }
        return when (result) {
            is SniffResult.Found -> found(run, page, agent, result.media)
            is SniffResult.Failed -> run.failed(reasonName(result.reason), errorOf(run.sourceId, page, pending.url, result.reason))
        }
    }

    /** One run of the sniffer; the engine stops waiting a little after the sniffer's own time. */
    private suspend fun runOnce(request: SniffRequest): SniffResult =
        withTimeoutOrNull(request.timeoutMillis + GRACE_MILLIS) { sniffer.sniff(request) } ?: SniffResult.Failed(SniffFailure.Timeout)

    private fun couldNotOpen(
        page: WebUrl,
        failure: Exception,
    ) = AppError.Source("The player at ${page.host} could not be opened: ${failure.message ?: "unknown error"}")

    /** A miss worth a second run: the page gave nothing in time, or settled without a stream. */
    private fun SniffResult.isMiss(): Boolean =
        this is SniffResult.Failed && (reason == SniffFailure.NoStream || reason == SniffFailure.Timeout)

    /** The time left of the host's cool-down after its last success, else the plain pause. */
    private suspend fun pauseBeforeSecondRun(
        host: String,
        again: SniffRetry,
    ): Long {
        val found = lastFoundLock.withLock { lastFound[host] } ?: return again.pauseMillis
        val since = (clock.now() - found).inWholeMilliseconds
        return if (since in 0 until again.coolDownMillis) again.coolDownMillis - since else again.pauseMillis
    }

    private fun found(
        run: Run,
        page: WebUrl,
        agent: String,
        media: List<SniffedMedia>,
    ): Outcome<List<VideoStream>> {
        val accepted = media.filter { SniffGuards.accept(it, page.host) }.distinctBy { it.url }.take(MAX_STREAMS)
        if (accepted.isEmpty()) return run.failed("NoStream", AppError.Source("The player at ${page.host} gave no stream."))
        val streams = accepted.map { streamOf(it, run.pending, agent) }
        run.note("sniffer", "found", streams.map { it.url })
        return Outcome.Success(streams)
    }

    private fun streamOf(
        media: SniffedMedia,
        pending: VideoStream,
        agent: String,
    ): VideoStream =
        VideoStream(
            url = media.url,
            label = pending.label,
            headers = SniffGuards.headersFor(media, pending.url, agent),
            subtitles = pending.subtitles,
            intro = pending.intro,
            outro = pending.outro,
            type = SniffGuards.typeOf(media),
            server = pending.server,
        )

    private suspend fun errorOf(
        sourceId: String,
        page: WebUrl,
        address: String,
        reason: SniffFailure,
    ): AppError =
        when (reason) {
            SniffFailure.Timeout -> AppError.Source("The player at ${page.host} did not give a stream in time.")
            SniffFailure.NoStream -> AppError.Source("The player at ${page.host} gave no stream.")
            SniffFailure.Blocked -> AppError.Source("The player at ${page.host} was blocked.")
            SniffFailure.Unsupported -> AppError.Source(CANNOT_OPEN)
            SniffFailure.Cancelled -> AppError.Source("Opening the player at ${page.host} was cancelled.")
            is SniffFailure.NeedsCheck -> challengeOf(sourceId, page, address, reason.origin)
        }

    // The viewer can finish a check only at an origin the source may reach, so any other is told as plain text. The page the check was
    // met at is noted for the Verify button: a check that guards only that page is not shown at the site's root.
    private suspend fun challengeOf(
        sourceId: String,
        page: WebUrl,
        address: String,
        claimed: String,
    ): AppError {
        val origin = hostPolicy.verifiedChallengeOrigin(sourceId, claimed)
        return if (origin == null) {
            AppError.Source("The player at ${page.host} is showing a security check.")
        } else {
            challengedPages?.note(sourceId, origin, challengedPageAddress(address, page))
            AppError.Challenge(origin, "Could not get past ${origin.substringAfter("://")}'s Cloudflare check.")
        }
    }

    private fun entryOf(pending: VideoStream) =
        EmbedEntry(
            url = pending.url,
            label = pending.label,
            headers = pending.headers,
            subtitles = pending.subtitles,
            intro = pending.intro,
            outro = pending.outro,
            server = pending.server,
        )

    private fun referer(headers: Map<String, String>): String? =
        headers.entries
            .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }

    private fun reasonName(reason: SniffFailure): String =
        when (reason) {
            SniffFailure.Timeout -> "Timeout"
            SniffFailure.NoStream -> "NoStream"
            SniffFailure.Blocked -> "Blocked"
            SniffFailure.Unsupported -> "Unsupported"
            SniffFailure.Cancelled -> "Cancelled"
            is SniffFailure.NeedsCheck -> "NeedsCheck"
        }

    private companion object {
        val NOT_WEB = AppError.Source("The player address is not a web address.")
    }
}

// Host and path of an address, never its credentials, query or fragment, for the log.
internal fun pageLabel(url: String): String {
    val page = parseWebUrl(url) ?: return "(not a web address)"
    val rest = url.substringAfter("://")
    val path = rest.substring(rest.takeWhile { it != '/' && it != '?' && it != '#' }.length).substringBefore('?').substringBefore('#')
    return (page.host + path).take(MAX_SHOWN)
}

/**
 * The manifest `hosts` of [sourceId] as the sniffer reads them: an empty set for any host, null when the source may reach none
 * (it is gone, or its list could not be read), which the sniffer treats as a refusal. Inkstone's policy answers null for any host.
 */
private suspend fun HostPolicy.sniffPatterns(sourceId: String): Set<String>? {
    val hosts = allowedHosts(sourceId) ?: return emptySet()
    return hosts.takeIf { it.isNotEmpty() }?.toSet()
}
