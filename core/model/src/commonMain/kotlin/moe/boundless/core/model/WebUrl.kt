package moe.boundless.core.model

/**
 * The part of an http or https address that decides where a request goes. [host] is the real destination: it is never
 * the text before an `@`, never a port, and always lower case, so it is safe to hand to [isHostAllowed].
 */
public data class WebUrl(
    /** `http` or `https`. */
    val scheme: String,
    /** Lower case, without brackets for an IPv6 address and without a trailing dot. */
    val host: String,
    /** The port when it differs from the scheme's default, else null. */
    val port: Int?,
) {
    private val isIpv6: Boolean get() = ':' in host

    /**
     * `scheme://host` with the port when it is not the default, and brackets round an IPv6 address. Clearance, saved
     * sessions and the per site request cap are keyed by it. Credentials in the address are not part of it.
     */
    val origin: String
        get() {
            val shown = if (isIpv6) "[$host]" else host
            return "$scheme://$shown" + (port?.let { ":$it" } ?: "")
        }
}

private const val MAX_PORT = 65_535
private const val HTTP_PORT = 80
private const val HTTPS_PORT = 443
private const val FIRST_PRINTABLE = ' '
private val hostCharacters = Regex("[A-Za-z0-9._-]+")
private val ipv6Characters = Regex("[0-9A-Fa-f:.]+")

/**
 * Reads [text] as an http or https address, strictly where it matters. Returns null for anything a browser could read
 * differently from this code in the part that decides the destination, the authority: another scheme, a space, control
 * character or backslash in it, a percent sign or non ASCII character in the host, an empty or malformed host, a bad
 * port. The path, query and fragment are left alone, so `https://x.com/search?q=one piece` is accepted and the
 * transport encodes it, as Dart's `Uri.parse` did; only the authority has to be strict for an allowlist.
 *
 * `https://allowed.com@evil.com/` has the host `evil.com`: text before the last `@` is credentials. `Example.COM.` is
 * `example.com`. `[::1]:8080` is the IPv6 host `::1` on port 8080.
 */
public fun parseWebUrl(text: String): WebUrl? {
    val scheme = SCHEMES.firstOrNull { text.startsWith("$it://", ignoreCase = true) } ?: return null
    val afterScheme = text.substring(scheme.length + 3)
    val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
    if (authority.any { it <= FIRST_PRINTABLE || it == '\u007f' || it == '\\' }) return null
    val hostAndPort = authority.substringAfterLast('@')
    val (rawHost, rawPort) = splitHostAndPort(hostAndPort) ?: return null
    val host = normalizeHost(rawHost) ?: return null
    if (!isValidPort(rawPort)) return null
    val port = rawPort.takeIf { it.isNotEmpty() }?.toInt()?.takeUnless { isDefaultPort(scheme, it) }
    return WebUrl(scheme, host, port)
}

private val SCHEMES = listOf("https", "http")

/** The host and the text after its colon, or null when the shape is wrong. The port text is empty when there is none. */
private fun splitHostAndPort(hostAndPort: String): Pair<String, String>? {
    if (hostAndPort.startsWith("[")) {
        val close = hostAndPort.indexOf(']')
        if (close < 0) return null
        val rest = hostAndPort.substring(close + 1)
        if (rest.isNotEmpty() && !rest.startsWith(":")) return null
        return hostAndPort.substring(0, close + 1) to rest.removePrefix(":")
    }
    if (hostAndPort.count { it == ':' } > 1) return null
    return hostAndPort.substringBefore(':') to hostAndPort.substringAfter(':', "")
}

private fun normalizeHost(raw: String): String? {
    if (raw.startsWith("[")) {
        val inside = raw.removeSurrounding("[", "]")
        return if (':' in inside && ipv6Characters.matches(inside)) inside.lowercase() else null
    }
    val host = raw.removeSuffix(".").lowercase()
    if (host.isEmpty() || !hostCharacters.matches(host)) return null
    return if (host.split('.').any { it.isEmpty() }) null else host
}

/** An empty port is fine: the address names none. */
private fun isValidPort(text: String): Boolean =
    text.isEmpty() || (text.length <= 5 && text.all { it in '0'..'9' } && text.toInt() <= MAX_PORT)

private fun isDefaultPort(
    scheme: String,
    port: Int,
): Boolean = (scheme == "http" && port == HTTP_PORT) || (scheme == "https" && port == HTTPS_PORT)
