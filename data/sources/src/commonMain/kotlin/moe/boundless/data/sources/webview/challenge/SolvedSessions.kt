package moe.boundless.data.sources.webview.challenge

import moe.boundless.core.model.parseWebUrl
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.LoginResult
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.ChallengeMode
import moe.boundless.data.sources.webview.ChallengeSession

/** The lower case host of an origin, for messages. Falls back to the text itself when it is not an address. */
internal fun hostOfOrigin(origin: String): String = parseWebUrl(origin)?.host ?: origin

/**
 * The session a cleared check leaves behind, or null when the browser reported no cookie at all (a page that loaded
 * without any check): there is nothing to reuse, and an empty cookie header must never be saved or sent.
 *
 * The agent is the one the browser really used (blank when it did not say, which counts as absent). The expiry is the
 * clearance cookie's own, else [SourceLimits.defaultClearance] from [nowEpochMillis], a value inside Cloudflare's usual
 * 15 to 45 minutes so a stale session cannot outlive the real cookie by much. [existingMode] is what the site was already
 * filed as: a site that needs a web view for every page stays so, and a new one is provisionally a cookie bridge until
 * the HTTP client finds out on first use.
 */
internal fun sessionFromSolve(
    request: ChallengeRequest,
    result: ChallengeResult,
    existingMode: ChallengeMode?,
    nowEpochMillis: Long,
): ChallengeSession? {
    val cookies = result.cookieHeader?.takeIf { it.isNotBlank() } ?: return null
    return ChallengeSession(
        origin = request.origin,
        cookieHeader = cookies,
        userAgent = result.userAgent.orEmpty(),
        mode = existingMode ?: ChallengeMode.CookieBridge,
        solvedAtEpochMillis = nowEpochMillis,
        expiresAtEpochMillis = result.cookieExpiresAtEpochMillis ?: (nowEpochMillis + SourceLimits.defaultClearance.inWholeMilliseconds),
    )
}

/**
 * The session a reader's login leaves behind, or null when the browser captured no cookie. The expiry is the longest
 * cookie expiry, else [SourceLimits.loginSession] from [nowEpochMillis]: guessing too long costs one later 401 that sends
 * the reader back to log in, while guessing too short forgets a login the site would have honoured for weeks. The mode is
 * provisional, as for a solve.
 */
internal fun sessionFromLogin(
    origin: String,
    result: LoginResult,
    nowEpochMillis: Long,
): ChallengeSession? {
    val cookies = result.cookieHeader?.takeIf { result.captured && it.isNotBlank() } ?: return null
    return ChallengeSession(
        origin = origin,
        cookieHeader = cookies,
        userAgent = result.userAgent.orEmpty(),
        mode = ChallengeMode.CookieBridge,
        solvedAtEpochMillis = nowEpochMillis,
        expiresAtEpochMillis = result.longestCookieExpiresAtEpochMillis ?: (nowEpochMillis + SourceLimits.loginSession.inWholeMilliseconds),
    )
}
