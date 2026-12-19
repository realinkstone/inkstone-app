package moe.boundless.core.network

/**
 * Where plain http may go: names and addresses that only exist on the reader's own network (loopback, private and link local ranges,
 * Tailscale's 100.64/10, single label names and .local, .lan, .home.arpa, .internal). The same reach iOS allows with
 * NSAllowsLocalNetworking, so every platform agrees. Anything else needs https.
 */
public object PlainHttp {
    public fun allowed(host: String): Boolean {
        val name =
            host
                .trim()
                .trimStart('[')
                .trimEnd(']')
                .trimEnd('.')
                .lowercase()
        if (name.isEmpty()) return false
        if (name.contains(':')) return ipv6Local(name)
        ipv4(name)?.let { return ipv4Local(it) }
        if (!name.contains('.')) return true
        return LOCAL_SUFFIXES.any { name == it || name.endsWith(".$it") }
    }

    private val LOCAL_SUFFIXES = listOf("localhost", "local", "lan", "home.arpa", "internal")

    private fun ipv4(name: String): IntArray? {
        val parts = name.split('.')
        if (parts.size != 4) return null
        val octets = parts.map { part -> part.toIntOrNull()?.takeIf { part.isNotEmpty() && it in 0..255 } ?: return null }
        return octets.toIntArray()
    }

    private fun ipv4Local(o: IntArray): Boolean =
        o[0] == 127 ||
            o[0] == 10 ||
            (o[0] == 172 && o[1] in 16..31) ||
            (o[0] == 192 && o[1] == 168) ||
            (o[0] == 169 && o[1] == 254) ||
            (o[0] == 100 && o[1] in 64..127)

    private fun ipv6Local(name: String): Boolean {
        val address = name.substringBefore('%')
        if (address == "::1") return true
        val first = address.substringBefore(':').toIntOrNull(16) ?: return false
        return (first and 0xfe00) == 0xfc00 || (first and 0xffc0) == 0xfe80
    }
}
