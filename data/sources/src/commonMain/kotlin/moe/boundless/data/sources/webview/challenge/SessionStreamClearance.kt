package moe.boundless.data.sources.webview.challenge

import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.parseWebUrl
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.images.COOKIE_HEADER
import moe.boundless.data.sources.images.USER_AGENT_HEADER
import moe.boundless.data.sources.images.declaredHeaders
import moe.boundless.data.sources.images.headerValue
import moe.boundless.data.sources.images.setHeader
import moe.boundless.data.sources.runtime.StreamClearance
import moe.boundless.data.sources.webview.ChallengeSessionStore
import kotlin.time.Clock

/**
 * The [StreamClearance] over the saved sessions ([ChallengeSessionStore]) and the source's host policy.
 *
 * For a stream whose address is on a host with a live saved session, the session's cookies go in `Cookie` and the agent the
 * check was solved under in `User-Agent`, so the player's request looks like the browser that was cleared. That is the same
 * pair the engine puts on the source's own requests to that host. Nothing is attached when:
 *
 * - the source may not reach the stream's host (a source cannot make the app send the viewer's session anywhere it names);
 * - the session has expired or has no cookies, or the origin has none;
 * - the source set a `Cookie` itself, which it keeps as it is, agent included;
 * - a subtitle or audio file of the stream is on another origin the source may not reach. The player fetches those with the
 *   stream's headers, so the cookie would travel there.
 *
 * A `User-Agent` the source set is replaced by the session's, because a clearance cookie is useless beside any other agent.
 * Only the stream's own origin is looked up: its subtitle and audio files ride the same headers. No value is ever logged.
 */
internal class SessionStreamClearance(
    private val sessions: ChallengeSessionStore,
    private val hostPolicy: HostPolicy,
    private val clock: Clock,
) : StreamClearance {
    override suspend fun apply(
        sourceId: String,
        stream: VideoStream,
    ): VideoStream {
        if (stream.headers.headerValue(COOKIE_HEADER) != null) return stream
        val origin = parseWebUrl(stream.url)?.origin ?: return stream
        if (hostPolicy.checkAddress(sourceId, stream.url) !is AddressAccess.Allowed) return stream
        val session = sessions.sessionFor(origin) ?: return stream
        if (session.isExpired(clock.now().toEpochMilliseconds()) || session.cookieHeader.isBlank()) return stream
        if (!sideFilesMayCarry(sourceId, origin, stream)) return stream
        val headers = declaredHeaders(stream.headers)
        headers.setHeader(COOKIE_HEADER, session.cookieHeader)
        if (session.userAgent.isNotBlank()) headers.setHeader(USER_AGENT_HEADER, session.userAgent)
        return stream.copy(headers = headers)
    }

    // The subtitle and audio files of one stream share its headers, so each is on the stream's origin or on one the source may reach.
    // An address that is not http or https is never fetched with them.
    private suspend fun sideFilesMayCarry(
        sourceId: String,
        origin: String,
        stream: VideoStream,
    ): Boolean {
        val files = stream.subtitles.map { it.url } + stream.audio.map { it.url }
        return files.all { url ->
            val site = parseWebUrl(url) ?: return@all true
            site.origin == origin || hostPolicy.checkAddress(sourceId, url) is AddressAccess.Allowed
        }
    }
}
