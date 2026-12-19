package moe.boundless.core.model

/**
 * A stream whose own address carries a query (a token) that the addresses inside its playlists leave out. The page that had the
 * stream added the query to every request itself, so a player that follows the playlists as they are written is refused (401 or
 * 403) at the first address with none. Whoever fetches for the player carries the query onto such addresses, but only after a host
 * has refused one once ([isRefusal]): a stream that works as it is written is never changed. The Apple twin is `HLSQueryCarry`.
 */
public class HlsQueryCarry private constructor(
    /** The stream's query as written, without the `?`. */
    public val query: String,
    /** The stream's host, lower case: only addresses on it are given the query. */
    public val host: String,
) {
    /** Whether [url] is an address the query is missing from: on the stream's host, with no query of its own. */
    public fun needs(url: String): Boolean = parseWebUrl(url)?.host == host && queryOf(url).isEmpty()

    /** [url] with the stream's query (and its own fragment, if it has one). */
    public fun carried(url: String): String {
        val fragment = url.substringAfter('#', "")
        val bare = url.substringBefore('#').substringBefore('?')
        return "$bare?$query" + if ('#' in url) "#$fragment" else ""
    }

    public companion object {
        /** The carry for the stream at [streamUrl], or null when that address has no query or is not a web address. */
        public fun of(streamUrl: String): HlsQueryCarry? {
            val web = parseWebUrl(streamUrl) ?: return null
            val query = queryOf(streamUrl)
            return if (query.isEmpty()) null else HlsQueryCarry(query, web.host)
        }

        /** 401 and 403: what a host answers when the address lacks something it wants. */
        public fun isRefusal(status: Int): Boolean = status == HTTP_UNAUTHORIZED || status == HTTP_FORBIDDEN

        private fun queryOf(url: String): String = url.substringBefore('#').substringAfter('?', "")

        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
    }
}
