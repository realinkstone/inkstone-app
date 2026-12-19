package moe.boundless.data.sources

private val trailingSlashes = Regex("/+$")
private val schemeAndHost = Regex("^[a-zA-Z][a-zA-Z\\d+.\\-]*://([^/?#]+)")

/** The repository URL as typed, without surrounding whitespace or trailing slashes. */
public fun normalizeRepoUrl(url: String): String = url.trim().replace(trailingSlashes, "")

/** A display name for a repository that has none: its host, or the whole URL when it has no scheme. */
public fun deriveRepoName(url: String): String = schemeAndHost.find(url)?.groupValues?.get(1) ?: url

/**
 * Whether [url] (already normalized) is https with a host, or http to localhost or 127.0.0.1 (a repository served from the same
 * machine). A shape check only: the fetch proves the repository. Code from a plain http repository could be swapped on the way.
 */
public fun isValidRepoUrl(url: String): Boolean {
    val authority = schemeAndHost.find(url)?.groupValues?.get(1) ?: return false
    val scheme = url.substringBefore("://").lowercase()
    val host = authority.substringAfterLast('@').substringBeforeLast(':').lowercase()
    if (host.isEmpty()) return false
    return scheme == "https" || (scheme == "http" && host in LOCAL_HOSTS)
}

private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1")
