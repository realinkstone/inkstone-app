package moe.boundless.data.sources.runtime

import moe.boundless.core.network.HttpTransport

/**
 * The reader's own servers (Komga and later kinds) keep their login in the secret store, never in a title, a cover address, a
 * chapter or a saved page list. Whoever fetches something of a server source asks here, at fetch time: the image loaders, the
 * download fetcher and the book resolver.
 *
 * [headersFor] answers only when [sourceId] is a server's and the address is on that server's own origin, so a link that points
 * anywhere else never carries the login.
 */
public interface ServerAuth {
    /** The login headers for [url] of the server source [sourceId], or null when it is not a server's or the origin differs. */
    public suspend fun headersFor(
        sourceId: String,
        url: String,
    ): Map<String, String>?

    /**
     * The address to fetch [url] at. A server whose images or files take the login in the query (Kavita) gets it added here, at fetch
     * time and for its own origin only, so the stored address never holds it. Every other address comes back unchanged.
     */
    public suspend fun urlFor(
        sourceId: String,
        url: String,
    ): String = url

    /**
     * The transport that reaches the server source [sourceId] (plain http allowed, its pinned certificate trusted, redirects kept on
     * its own origin), or null when it is not a server's.
     */
    public fun transportFor(sourceId: String): HttpTransport?

    /** The answer of a graph with no servers. */
    public companion object None : ServerAuth {
        override suspend fun headersFor(
            sourceId: String,
            url: String,
        ): Map<String, String>? = null

        override fun transportFor(sourceId: String): HttpTransport? = null
    }
}
