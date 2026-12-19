package moe.boundless.data.sources.failure

/** What went wrong reaching a site, from the words of the error. */
public enum class NetworkProblem {
    /** The name could not be looked up: a DNS failure, often a VPN, Private Relay or Secure DNS. */
    Lookup,

    /** The device has no connection. */
    Offline,

    /** The site did not answer in time. */
    Timeout,

    /** The secure connection could not be made: a filter on the network cutting it, a bad certificate or a device date far off. */
    Secure,

    /** The connection was refused, reset or lost. */
    Connection,
}

/** A [problem] and the [hosts] it was reported for, which may be none when the error names no site. */
public data class NetworkTrouble(
    val problem: NetworkProblem,
    val hosts: List<String>,
)

/**
 * Reads an error text for a network problem and says it in a plain sentence. The texts come from the engine ("Could not reach
 * <host>: <detail>") and the platform's own words: `NSURLErrorDomain` codes on Apple, `UnknownHostException` and friends on
 * Android and the JVM.
 */
public object NetworkTexts {
    private const val HOST = "[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?)+"

    private val reached = Regex("Could not reach ($HOST):")
    private val resolving = Regex("resolve host \"?($HOST)\"?", RegexOption.IGNORE_CASE)

    private val lookup =
        listOf(
            "-1003",
            "hostname could not be found",
            "could not be resolved",
            "unknownhostexception",
            "unable to resolve host",
            "no address associated with hostname",
            "nodename nor servname",
            "name or service not known",
            "temporary failure in name resolution",
        )
    private val offline = listOf("-1009", "internet connection appears to be offline", "network is unreachable", "no route to host")
    private val timeout = listOf("-1001", "timed out", "did not answer in time", "timeout")
    private val secure =
        listOf(
            "-1200",
            "-1201",
            "-1202",
            "-1203",
            "-1204",
            "-1205",
            "-1206",
            "certificate",
            "tls error",
            "secure connection to fail",
            "sslhandshakeexception",
            "sslpeerunverifiedexception",
            "trust anchor for certification path",
        )
    private val connection =
        listOf(
            "-1004",
            "-1005",
            "could not connect to the server",
            "connection reset",
            "connection refused",
            "connection lost",
            "connection was lost",
            "failed to connect",
        )

    private val order =
        listOf(
            NetworkProblem.Lookup to lookup,
            NetworkProblem.Offline to offline,
            NetworkProblem.Timeout to timeout,
            NetworkProblem.Secure to secure,
            NetworkProblem.Connection to connection,
        )

    /**
     * The most telling problem [text] reports (a failed lookup before an offline phone before a timeout before a dropped
     * connection), with the hosts named in the parts of the text that report it. An error that joins several ("A; B") is read
     * part by part. Null when the text reports none.
     */
    public fun troubleIn(text: String): NetworkTrouble? {
        val parts = text.split("; ").ifEmpty { listOf(text) }
        for ((problem, words) in order) {
            val hit = parts.filter { part -> words.any { part.contains(it, ignoreCase = true) } }
            if (hit.isEmpty()) continue
            val hosts = hit.flatMap(::hostsIn).map { it.lowercase() }.distinct()
            return NetworkTrouble(problem, hosts)
        }
        return null
    }

    private fun hostsIn(part: String): List<String> =
        (reached.findAll(part).map { it.groupValues[1] } + resolving.findAll(part).map { it.groupValues[1] }).toList()

    /** One plain sentence for [trouble], which the viewer can act on. */
    public fun sentence(trouble: NetworkTrouble): String {
        val sites = names(trouble.hosts)
        return when (trouble.problem) {
            NetworkProblem.Lookup -> {
                "This device could not look up ${sites ?: "the site"}. Check the connection, a VPN, Private Relay or Secure DNS."
            }

            NetworkProblem.Offline -> {
                "This device looks offline. Check the connection and try again."
            }

            NetworkProblem.Timeout -> {
                "${sites ?: "The site"} did not answer in time. Check the connection and try again."
            }

            NetworkProblem.Secure -> {
                "The secure connection to ${sites ?: "the site"} could not be made. A filter on the network may be cutting it, or the " +
                    "date on this device is off. Another server, another network or a VPN may work."
            }

            NetworkProblem.Connection -> {
                "The connection to ${sites ?: "the site"} dropped. Check the connection and try again."
            }
        }
    }

    /** `a`, `a and b`, `a, b and c`, or null for none. */
    internal fun names(hosts: List<String>): String? =
        when (hosts.size) {
            0 -> null
            1 -> hosts[0]
            else -> hosts.dropLast(1).joinToString(", ") + " and " + hosts.last()
        }
}
