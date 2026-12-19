package moe.boundless.data.sources.http

import moe.boundless.data.sources.webview.ChallengeSession

private const val USER_AGENT = "User-Agent"
private const val COOKIE = "Cookie"

/**
 * [headers] with the one browser identity every source request presents. Cloudflare honours a clearance cookie only
 * beside the user agent it was issued to, so the agent is the live [session]'s (a blank one counts as absent, an empty
 * `User-Agent` reads as a script), else the source's own non empty one, else [deviceUserAgent], the device web view's,
 * never the HTTP library's. A [session]'s cookies replace any `Cookie` the source set. Names compare ignoring case, as
 * HTTP's do, so a source's lower case `user-agent` is never doubled.
 */
internal fun withBrowserIdentity(
    headers: Map<String, String>,
    session: ChallengeSession?,
    deviceUserAgent: String,
): Map<String, String> {
    val merged = LinkedHashMap<String, String>()
    var sourceAgent: String? = null
    for ((name, value) in headers) {
        when (name.lowercase()) {
            "user-agent" -> if (value.isNotEmpty()) sourceAgent = value
            "cookie" -> if (session == null) merged[name] = value
            else -> merged[name] = value
        }
    }
    merged[USER_AGENT] = session?.userAgent?.takeIf { it.isNotBlank() } ?: sourceAgent ?: deviceUserAgent
    if (session != null) merged[COOKIE] = session.cookieHeader
    return merged
}
