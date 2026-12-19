package moe.boundless.core.model

/**
 * Whether [host] is covered by allowlist entry [pattern]: an exact hostname, or a leading `*.` for a host's
 * subdomains. The wildcard needs the real dot boundary, so `*.example.com` covers `api.example.com` but not
 * `example.com` itself and not `evilexample.com`. Comparison ignores case, as hostnames do.
 */
public fun hostMatchesPattern(
    pattern: String,
    host: String,
): Boolean {
    val wanted = pattern.lowercase()
    val actual = host.lowercase()
    return if (wanted.startsWith("*.")) actual.endsWith(wanted.substring(1)) else wanted == actual
}

/**
 * Whether a source may reach [host]. A source that declared no [hosts] is unrestricted, and so is any source the
 * reader switched to [allowAllHosts]. Otherwise [host] must match at least one entry.
 */
public fun isHostAllowed(
    hosts: List<String>,
    allowAllHosts: Boolean,
    host: String,
): Boolean = allowAllHosts || hosts.isEmpty() || hosts.any { hostMatchesPattern(it, host) }

private val IPV4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
private const val IPV4_MAPPED = "::ffff:"

/**
 * Whether [host] names this device or a private network and not a public site: `localhost`, a name with no dot, `.local` and
 * `.internal` names, and the loopback, private, shared, link local, multicast and reserved ranges of IPv4 and IPv6. An IPv4
 * address written inside an IPv6 one counts as the IPv4 one. [host] is a parsed host, without brackets or a port. Nothing is
 * looked up, so a public name that resolves to a private address is not caught here.
 */
public fun isPrivateHost(host: String): Boolean {
    val lower = host.lowercase()
    if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local") || lower.endsWith(".internal")) return true
    if (lower.contains(':')) return isPrivateIpv6(lower)
    val match = IPV4.matchEntire(lower) ?: return !lower.contains('.')
    val parts = match.groupValues.drop(1).map { it.toInt() }
    if (parts.any { it > MAX_OCTET }) return true
    val (a, b) = parts
    return a == 0 || a == 10 || a == 127 || (a == 100 && b in 64..127) || (a == 169 && b == 254) || (a == 172 && b in 16..31) ||
        (a == 192 && b == 168) || a >= 224
}

private const val MAX_OCTET = 255

// Loopback, the unspecified address, link local (fe80::/10), unique local (fc00::/7), multicast, and any IPv4 address inside one.
private fun isPrivateIpv6(host: String): Boolean {
    if (host.startsWith(IPV4_MAPPED)) {
        val inner = host.removePrefix(IPV4_MAPPED)
        return if ('.' in inner) isPrivateHost(inner) else true
    }
    return host == "::1" || host == "::" || host.startsWith("fe8") || host.startsWith("fe9") || host.startsWith("fea") ||
        host.startsWith("feb") || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("ff")
}
