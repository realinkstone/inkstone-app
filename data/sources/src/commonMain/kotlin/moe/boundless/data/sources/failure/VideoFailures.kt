package moe.boundless.data.sources.failure

import moe.boundless.core.common.AppError
import moe.boundless.core.common.VideoFailure
import moe.boundless.core.common.VideoFailureKind
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.engine.verifiedChallengeOrigin

/**
 * Turns the [AppError] of a `getChapters` or `getVideos` call into a [VideoFailure] the player can act on.
 *
 * A `Challenge` keeps its origin: the engine already checked it against the extension's allowed hosts. A `Source` error is read
 * for the engine's security check sentences ([ChallengeTexts]), because an extension may catch the host's `challenge` rejection
 * and throw an error of its own that only repeats the words. Each host found becomes an origin, and an origin stays only when
 * the extension's host policy allows it, the same bar as the engine's own check, so a source cannot point the viewer at a site
 * of its choosing. A `Source` or `Network` text that reports a failed lookup, an offline phone, a timeout or a dropped connection
 * is said in a plain sentence ([NetworkTexts]).
 *
 * Without a host policy no origin is ever kept.
 */
public class VideoFailures internal constructor(
    private val hostPolicy: HostPolicy?,
) {
    /** A classifier that keeps no origin from text, for a graph without the engine's host policy. */
    public constructor() : this(null)

    /** The failure for [error] of a call to the extension [sourceId]. */
    public suspend fun classify(
        sourceId: String,
        error: AppError,
    ): VideoFailure =
        when (error) {
            is AppError.Challenge -> challenge(listOf(error.origin), error.message, extra = null)
            is AppError.Blocked -> blocked(error)
            is AppError.Network -> network(error.message, VideoFailureKind.Network)
            is AppError.Http -> VideoFailure(VideoFailureKind.Network, error.message)
            is AppError.Source -> fromSourceText(sourceId, error.message)
            is AppError.Parse -> VideoFailure(VideoFailureKind.Source, error.message)
            is AppError.NotFound -> VideoFailure(VideoFailureKind.NotFound, error.message)
            is AppError.InvalidInput -> VideoFailure(VideoFailureKind.Unsupported, error.message)
            is AppError.Storage -> VideoFailure(VideoFailureKind.Other, error.message)
        }

    private suspend fun fromSourceText(
        sourceId: String,
        text: String,
    ): VideoFailure {
        val origins = allowedOrigins(sourceId, ChallengeTexts.originsIn(text))
        val trouble = NetworkTexts.troubleIn(text)
        return when {
            origins.isNotEmpty() -> challenge(origins, text, extra = trouble?.let(NetworkTexts::sentence))
            trouble != null -> network(text, VideoFailureKind.Network)
            else -> VideoFailure(VideoFailureKind.Source, text)
        }
    }

    // The origins the policy returns, never the text's own, so a case, a port or a path in the claim cannot reach the screen.
    private suspend fun allowedOrigins(
        sourceId: String,
        claimed: List<String>,
    ): List<String> {
        val policy = hostPolicy ?: return emptyList()
        return claimed.mapNotNull { policy.verifiedChallengeOrigin(sourceId, it) }.distinct()
    }

    private fun challenge(
        origins: List<String>,
        text: String,
        extra: String?,
    ): VideoFailure {
        val sites = NetworkTexts.names(origins.map { it.substringAfter("://") }) ?: "The site"
        val verb = if (origins.size > 1) "are" else "is"
        val head = "$sites $verb showing a security check this app could not pass alone. Verify in the browser, then try again."
        return VideoFailure(VideoFailureKind.Challenge, listOfNotNull(head, extra).joinToString(" "), origins, detail = text)
    }

    private fun network(
        text: String,
        kind: VideoFailureKind,
    ): VideoFailure {
        val trouble = NetworkTexts.troubleIn(text) ?: return VideoFailure(kind, text)
        return VideoFailure(kind, NetworkTexts.sentence(trouble), detail = text, host = trouble.hosts.firstOrNull())
    }

    private fun blocked(error: AppError.Blocked): VideoFailure {
        val host =
            BLOCKED_HOST
                .find(error.message)
                ?.groupValues
                ?.get(1)
                ?.takeIf { it.isNotBlank() }
        val message = if (host == null) error.message else "$host is not on this extension's allowed hosts list."
        return VideoFailure(VideoFailureKind.Blocked, message, detail = error.message.takeIf { it != message }, host = host)
    }

    private companion object {
        val BLOCKED_HOST = Regex("Host \"([^\"]*)\" is not on this source's allowed hosts list\\.")
    }
}
