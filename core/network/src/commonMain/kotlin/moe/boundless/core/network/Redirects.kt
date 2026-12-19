package moe.boundless.core.network

/** How many redirects one exchange follows, as `package:http` did. The next one fails the exchange. */
internal const val MAX_REDIRECTS: Int = 5

/** The next request of a redirect chain. */
internal class RedirectStep(
    val method: String,
    val url: String,
    /** True when the body must not travel on, because a POST turned into a GET. */
    val dropBody: Boolean,
)

private val redirectStatuses = setOf(301, 302, 303, 307, 308)
private val schemeStart = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")

/**
 * Where a reply sends the request next, or null when the reply is the final answer. The rules are the Flutter client's
 * (`dart:io`): a GET or HEAD follows any redirect with the same method, a POST follows only a 303 and becomes a GET, and
 * every other method is never redirected. A reply with no usable `Location`, or one pointing off http and https, is
 * handed back as it is.
 */
internal fun nextRedirect(
    method: String,
    status: Int,
    location: String?,
    currentUrl: String,
): RedirectStep? {
    if (status !in redirectStatuses || location.isNullOrBlank()) return null
    val readsOnly = method == "GET" || method == "HEAD"
    val turnsToGet = method == "POST" && status == 303
    if (!readsOnly && !turnsToGet) return null
    val target = resolveLocation(currentUrl, location.trim()) ?: return null
    return RedirectStep(method = if (turnsToGet) "GET" else method, url = target, dropBody = turnsToGet)
}

/**
 * The address [location] names relative to [base] (RFC 3986 section 5), kept as the server wrote it so a `+` or a
 * percent sequence in the query survives. Null for any scheme other than http and https.
 */
internal fun resolveLocation(
    base: String,
    location: String,
): String? {
    val scheme =
        schemeStart
            .find(location)
            ?.value
            ?.dropLast(1)
            ?.lowercase()
    if (scheme != null) return location.takeIf { scheme == "http" || scheme == "https" }
    val parts = splitUrl(base) ?: return null
    return when {
        location.startsWith("//") -> "${parts.scheme}:$location"
        location.startsWith("/") -> parts.origin + normalizePathPart(location)
        location.startsWith("?") -> parts.origin + parts.path + location
        location.startsWith("#") -> parts.origin + parts.path + parts.query + location
        else -> parts.origin + normalizePathPart(parts.path.substringBeforeLast('/', "") + "/" + location)
    }
}

/** True when [from] and [to] name different sites, so credentials must not follow the request. */
internal fun isOtherSite(
    from: String,
    to: String,
): Boolean = splitUrl(from)?.origin?.lowercase() != splitUrl(to)?.origin?.lowercase()

private class UrlParts(
    val scheme: String,
    val authority: String,
    val path: String,
    /** With its question mark, or empty. */
    val query: String,
) {
    val origin: String get() = "$scheme://$authority"
}

private fun splitUrl(url: String): UrlParts? {
    val scheme = schemeStart.find(url)?.value?.dropLast(1) ?: return null
    val afterScheme = url.substring(scheme.length).removePrefix(":").removePrefix("//")
    val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
    val rest = afterScheme.substring(authority.length).substringBefore('#')
    val path = rest.substringBefore('?')
    val query = rest.substring(path.length)
    return UrlParts(scheme, authority, path.ifEmpty { "/" }, query)
}

/** Applies dot segments to the path in front of the first `?` or `#`, leaving the rest as it is. */
private fun normalizePathPart(pathAndRest: String): String {
    val end = pathAndRest.indexOfFirst { it == '?' || it == '#' }.let { if (it < 0) pathAndRest.length else it }
    val kept = ArrayList<String>()
    val segments = pathAndRest.substring(0, end).split('/')
    for ((index, segment) in segments.withIndex()) {
        val last = index == segments.lastIndex
        when (segment) {
            "." -> {
                if (last) kept += ""
            }

            ".." -> {
                if (kept.size > 1) kept.removeAt(kept.lastIndex)
                if (last) kept += ""
            }

            else -> {
                kept += segment
            }
        }
    }
    val path = kept.joinToString("/").let { if (it.startsWith("/")) it else "/$it" }
    return path + pathAndRest.substring(end)
}

/**
 * Whether [url] names this device or a local network by address: localhost, a loopback, private, link local or unique local
 * literal. A redirect from a public site into one of these is refused, so a hostile page cannot make the app call a router or a
 * service on the same machine. A request that starts on such an address (a server on the reader's own network) may stay there.
 */
internal fun isLocalAddress(url: String): Boolean {
    val authority =
        url
            .substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
    val host =
        (if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']') else authority.substringBeforeLast(':'))
            .trimEnd('.')
            .lowercase()
    if (host.isEmpty()) return false
    if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local") || host.endsWith(".internal")) return true
    val parts = host.split('.')
    if (parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.all { it.isDigit() } && p.toInt() in 0..255 }) {
        val a = parts[0].toInt()
        val b = parts[1].toInt()
        return a == 0 || a == 10 || a == 127 || (a == 169 && b == 254) || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
            (a == 100 && b in 64..127)
    }
    if (host.contains(':')) {
        return host == "::1" || host == "::" || host.startsWith("fe80") || host.startsWith("fc") || host.startsWith("fd") ||
            host.startsWith("::ffff:")
    }
    return false
}
