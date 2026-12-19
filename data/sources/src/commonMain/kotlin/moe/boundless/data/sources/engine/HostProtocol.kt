package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * The names of the channels a script uses to talk to the app. A script never calls into Kotlin: it leaves a message
 * `{c: channel, p: payload}` in an outbox, and the engine reads the outbox after every evaluate. Replies go back by
 * evaluating `__settle(id, ok, json)`.
 */
internal object HostChannels {
    /**
     * A source call finished. `{callId, ok: true, json}` with no `json` key for `undefined`, or
     * `{callId, ok: false, message, stack?, kind?, origin?}`. Handled inside the engine, which trusts `kind` as a label
     * only and `origin` not at all until `verifiedChallengeOrigin` has checked it.
     */
    const val SETTLE: String = "settle"

    /**
     * `App.createRequestManager(...).schedule(request)`. `{id, request: {url, method, headers, body}}`. Resolves
     * `{status, headers, data}` for any status. Rejects `blocked` (a host off the allowlist, a scheme that is not http
     * or https), `challenge` with its origin (a security check that could not be cleared), `notFound` (the source was
     * removed meanwhile) or `source` (the site could not be reached, a malformed request).
     */
    const val REQUEST: String = "request"

    /** `createRequestManager({rateLimit})`. `{requestsPerSecond, requestsPerMinute}`. No reply. */
    const val RATE_LIMIT: String = "rateLimit"

    /**
     * `createSourceStateManager().store`. `{id, key, value}`. Resolves `undefined`, or rejects `source` when the
     * platform store refuses or the source's state would pass `SourceLimits.MAX_STATE_BYTES`.
     */
    const val STATE_STORE: String = "stateStore"

    /** `createSourceStateManager().retrieve`. `{id, key}`. Replies with the value or undefined. */
    const val STATE_RETRIEVE: String = "stateRetrieve"

    /** `App.descrambleImage`. `{id, base64, headers}`. The handler always resolves with `{base64}` or `{error}`, it never rejects. */
    const val DESCRAMBLE: String = "descramble"

    /**
     * `App.requestBrowserVerification`. `{id, url}`. Resolves with undefined when the reader closes the page, or after
     * three minutes, and with `{error}` when the address is refused (see `checkAddress`). The handler never rejects.
     */
    const val VERIFY: String = "verify"

    /**
     * `App.executeInWebView`. `{id, html, url, baseUrl, script, timeoutMs, runBeforePageScripts}`. Resolves `{value}` or
     * `{error}`, a refused address included. The handler never rejects.
     */
    const val WEB_VIEW: String = "webView"

    /** `console.log` and friends. `{level, text}`. No reply. Handled inside the engine. */
    const val CONSOLE: String = "console"

    /**
     * `setTimeout` and `clearTimeout`. `{id, ms}` makes the engine fire `__fire(id)` after the delay, `{id, cancel: true}`
     * stops that wait. Handled inside the engine.
     */
    const val TIMER: String = "timer"
}

/** One message read from a script's outbox. [payload] carries the `id` to reply to when the channel expects an answer. */
internal data class HostMessage(
    val channel: String,
    val payload: JsonObject,
)

/**
 * Why a host call was refused, carried to the script as the rejection's `kind` so the engine can turn it back into the
 * matching [moe.boundless.core.common.AppError] when the source lets the rejection reach the caller unchanged.
 */
internal enum class HostErrorKind(
    /** The string in the rejection object's `kind` property. */
    val wire: String,
) {
    /** The call failed for a reason that is the source's to report: the site could not be reached, a bad request. */
    Source("source"),

    /** The app refused on purpose: the host is not on the source's allowlist. Becomes `AppError.Blocked`. */
    Blocked("blocked"),

    /**
     * A security check could not be cleared. Becomes `AppError.Challenge` and needs [HostReply.Reject.origin]. A source
     * can throw this kind itself with an origin of its choosing, so the engine builds the `AppError` only when
     * `verifiedChallengeOrigin(sourceId, origin)` returns the origin, and reports `AppError.Source` otherwise.
     */
    Challenge("challenge"),

    /** What the call needed is gone, such as the source being uninstalled mid call. Becomes `AppError.NotFound`. */
    NotFound("notFound"),
    ;

    companion object {
        /** The kind for a rejection's `kind` string, or null for text this version does not know. */
        fun fromWire(wire: String?): HostErrorKind? = entries.firstOrNull { it.wire == wire }
    }
}

/** What a handler answers a script with. */
internal sealed interface HostReply {
    /** Resolve the script's promise with [value]; null resolves with `undefined`. */
    data class Resolve(
        val value: JsonElement?,
    ) : HostReply

    /**
     * Reject the script's promise with the plain object `{message, kind, origin?}`. A plain object, not an `Error`,
     * because `Error.message` does not survive `JSON.stringify`. [origin] is the site a [HostErrorKind.Challenge] is about:
     * the handler sets it to the origin of a request the policy had already allowed, and the engine checks it again
     * when the rejection comes back, because a source could have forged it.
     */
    data class Reject(
        val kind: HostErrorKind,
        val message: String,
        val origin: String? = null,
    ) : HostReply

    /** The channel has no promise to settle. */
    data object None : HostReply
}

/** Answers one channel. Runs in a coroutine of its own, so a slow handler never blocks the script or other channels. */
internal interface HostChannelHandler {
    val channel: String

    /** Never throws except for cancellation: turn every failure into [HostReply.Reject] or the channel's own error shape. */
    suspend fun handle(
        payload: JsonObject,
        context: HostContext,
    ): HostReply
}
