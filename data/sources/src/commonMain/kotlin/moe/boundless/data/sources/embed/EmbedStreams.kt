package moe.boundless.data.sources.embed

import kotlinx.coroutines.CancellationException
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoStream
import moe.boundless.core.model.isPrivateHost
import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.SniffGuards
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.hostNotAllowedMessage
import moe.boundless.data.sources.http.SourceHttpClient
import moe.boundless.data.sources.webview.challenge.ChallengedPages
import kotlin.time.TimeSource

/** What opening one embed entry came to. */
internal sealed interface EmbedResult {
    /** One or more streams, never empty. */
    data class Streams(
        val streams: List<VideoStream>,
    ) : EmbedResult

    /** No resolver opens pages of [host], and the page is not one to open another way. */
    data class NoResolver(
        val host: String,
    ) : EmbedResult

    /** No resolver opens the page, but the source may reach it: [stream] (type `embed`) is kept to be opened when it is chosen. */
    data class Pending(
        val stream: VideoStream,
    ) : EmbedResult

    /** The entry was skipped for [error]. */
    data class Skipped(
        val error: AppError,
    ) : EmbedResult
}

/** Opens one embed entry of the source [sourceId]. */
internal fun interface EmbedStreams {
    suspend fun resolve(
        sourceId: String,
        entry: EmbedEntry,
    ): EmbedResult

    companion object {
        /** Opens nothing: every entry is skipped as having no resolver. */
        val None: EmbedStreams =
            EmbedStreams { _, entry -> EmbedResult.NoResolver(entry.host ?: entry.url) }
    }
}

/**
 * Finds the resolver for the entry's host and runs it. The page's host must pass the source's [hostPolicy], and the resolver's own
 * requests are checked by [EmbedHttp] the same way. A stream the resolver found is the player page's to name: its host is not held
 * to the source's list, which no manifest can keep up with (the players' CDNs rotate domains), but it must be a public web address,
 * so a page cannot point the player at this device or its network. One that is not is dropped with a warning. Subtitle files are
 * not checked, as for any stream: the player never sends them the source's cookie.
 *
 * A page with no resolver is kept as a pending stream when the source may reach its host and the host is not on
 * [SniffGuards.pageDenylist]; it is opened later, when the viewer chooses it. Any other such page has no resolver.
 *
 * A resolver may answer that only the viewer can open the page ([viewerPage]). It is kept as a pending stream of that kind when
 * this device can show a page to the viewer ([viewerPages]), and skipped with a sentence when it cannot.
 */
internal class ResolvingEmbedStreams(
    private val resolvers: EmbedResolvers,
    private val http: SourceHttpClient,
    private val hostPolicy: HostPolicy,
    private val errorLog: ErrorLog,
    private val viewerPages: () -> Boolean = { false },
    /** Where a check that stops a resolver's request is noted, for the Verify button. Null for nowhere. */
    private val challengedPages: ChallengedPages? = null,
) : EmbedStreams {
    override suspend fun resolve(
        sourceId: String,
        entry: EmbedEntry,
    ): EmbedResult {
        val trace = currentEmbedTrace() ?: return resolveUntraced(sourceId, entry)
        val started = TimeSource.Monotonic.markNow()
        val result = resolveUntraced(sourceId, entry)
        val via = parseWebUrl(entry.url)?.let { resolvers.forHost(it.host) }?.name ?: "none"
        val urls = (result as? EmbedResult.Streams)?.streams?.map { it.url }.orEmpty()
        val host = entry.host ?: entry.url.substringAfter("://").substringBefore('/')
        trace.note(
            EmbedTraceEntry(host, entry.label, entry.server, via, traceOutcome(result), started.elapsedNow().inWholeMilliseconds, urls),
        )
        return result
    }

    private suspend fun resolveUntraced(
        sourceId: String,
        entry: EmbedEntry,
    ): EmbedResult {
        val page = parseWebUrl(entry.url) ?: return EmbedResult.Skipped(AppError.Source("The embed address is not a web address."))
        val resolver = resolvers.forHost(page.host) ?: return pendingOrNone(sourceId, entry, page.host)
        when (val access = hostPolicy.checkAddress(sourceId, entry.url)) {
            is AddressAccess.Allowed -> Unit
            AddressAccess.NotHttp -> return EmbedResult.Skipped(AppError.Source("The embed address is not a web address."))
            is AddressAccess.NotAllowed -> return EmbedResult.Skipped(AppError.Blocked(hostNotAllowedMessage(access.url.host)))
            is AddressAccess.NotInstalled -> return EmbedResult.Skipped(AppError.NotFound("$sourceId is no longer available."))
        }
        val streams =
            try {
                resolver.resolve(entry, EmbedHttp(sourceId, http, hostPolicy, challengedPages))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                Outcome.Failure(AppError.Source("${resolver.name} could not be read: ${failure.message ?: "unknown error"}"))
            }
        return when (streams) {
            is Outcome.Failure -> {
                EmbedResult.Skipped(streams.error)
            }

            is Outcome.Success -> {
                if (streams.value.any {
                        it.needsViewer
                    }
                ) {
                    forViewer(entry, page.host)
                } else {
                    allowed(sourceId, entry, resolver, streams.value)
                }
            }
        }
    }

    // The page as the viewer's to open, or the reason it is not offered on a device that cannot show it to them.
    private fun forViewer(
        entry: EmbedEntry,
        host: String,
    ): EmbedResult =
        if (viewerPages()) {
            EmbedResult.Pending(viewerPage(entry))
        } else {
            EmbedResult.Skipped(
                AppError.Blocked("The player at $host asks each viewer to pass a check on its page, which the app cannot do."),
            )
        }

    // A host nothing opens is kept to be opened by the sniffer, if the source may reach it and the host is not a dead one.
    private suspend fun pendingOrNone(
        sourceId: String,
        entry: EmbedEntry,
        host: String,
    ): EmbedResult {
        if (SniffGuards.isPageDenied(host) || hostPolicy.checkAddress(sourceId, entry.url) !is AddressAccess.Allowed) {
            return EmbedResult.NoResolver(host)
        }
        val stream =
            VideoStream(
                url = entry.url,
                label = entry.label,
                headers = entry.headers,
                subtitles = entry.subtitles,
                intro = entry.intro,
                outro = entry.outro,
                type = VideoStream.EMBED_TYPE,
                server = entry.server,
            )
        return EmbedResult.Pending(stream)
    }

    // Every stream gets the entry's subtitles, skip spans and server, and is kept only when it is a public web address.
    private fun allowed(
        sourceId: String,
        entry: EmbedEntry,
        resolver: EmbedResolver,
        streams: List<VideoStream>,
    ): EmbedResult {
        val refused = mutableListOf<String>()
        val kept =
            streams.filter { stream ->
                val host = parseWebUrl(stream.url)?.host
                (host != null && !isPrivateHost(host)).also { ok -> if (!ok) refused += host ?: stream.url }
            }
        if (kept.isEmpty()) {
            val reason =
                if (refused.isEmpty()) {
                    AppError.Source("${resolver.name} found no stream.")
                } else {
                    AppError.Blocked(notPublicMessage(refused.first()))
                }
            return EmbedResult.Skipped(reason)
        }
        refused.distinct().forEach { host ->
            val message = "Embed ${entry.host}: ${resolver.name} stream on $host dropped. ${notPublicMessage(host)}"
            errorLog.record("Extension \"$sourceId\".getVideos: $message", LogLevel.Warning, source = sourceId)
        }
        return EmbedResult.Streams(kept.map { with(entry, resolver, it) })
    }

    private fun notPublicMessage(host: String): String = "\"$host\" is not a public web address, so a player page may not name it."

    private fun with(
        entry: EmbedEntry,
        resolver: EmbedResolver,
        stream: VideoStream,
    ): VideoStream =
        stream.copy(
            server = entry.server ?: resolver.name,
            subtitles = (entry.subtitles + stream.subtitles).distinctBy { it.url },
            intro = stream.intro ?: entry.intro,
            outro = stream.outro ?: entry.outro,
        )
}
