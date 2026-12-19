package moe.boundless.kmp.player.logic

/**
 * What the video cache keeps and under which key. The key is built from the address alone, never from a header or a cookie.
 *
 * Playlists, subtitle files and keys are not cached: a playlist can change under the same address, and a signed one points at pieces
 * with their own signatures, so a kept copy would go stale. What is cached is the media itself (segments and files), so a seek back or
 * a replay does not fetch it again. Media addressed with a signature in the query (`?token=...&expires=...`) is keyed without the query
 * only when the path names the file and every query parameter is a known signature parameter; then a stream asked for again, with a new
 * signature, finds its pieces. Any other query may choose the content (`?quality=720`, `?id=5`), so the whole address is the key.
 * Pure, so a test pins it.
 */
internal object VideoCacheKeys {
    private val MEDIA = setOf("ts", "m4s", "mp4", "m4v", "m4a", "mkv", "webm", "aac", "mp3", "cmfv", "cmfa", "mov", "ac3", "opus", "ogg")
    private val NEVER = setOf("m3u8", "m3u", "mpd", "vtt", "srt", "ass", "ssa", "key", "json", "xml", "txt")
    private val SIGNATURE =
        setOf(
            "token",
            "tk",
            "sig",
            "signature",
            "expires",
            "expire",
            "exp",
            "e",
            "st",
            "se",
            "sp",
            "sv",
            "hdnts",
            "hmac",
            "auth",
            "key-pair-id",
            "policy",
        )
    private val SIGNATURE_PREFIXES = listOf("x-amz-", "x-goog-")

    /** Whether the bytes of [url] may be cached: an http or https address that is not a playlist, a subtitle file or a key. */
    fun cacheable(url: String): Boolean {
        val address = Address.of(url) ?: return false
        return address.extension !in NEVER
    }

    /** The key [url] is cached under. */
    fun keyOf(url: String): String {
        val address = Address.of(url) ?: return url
        val signedOnly = address.names.isNotEmpty() && address.names.all(::isSignature)
        val pathNamesTheFile = address.extension in MEDIA
        return if (address.query.isEmpty() || (signedOnly && pathNamesTheFile)) address.base else address.withoutFragment
    }

    private fun isSignature(name: String): Boolean = name in SIGNATURE || SIGNATURE_PREFIXES.any { name.startsWith(it) }

    private class Address(
        val withoutFragment: String,
        val base: String,
        val query: String,
        val extension: String,
    ) {
        /** The lower case names of the query parameters. */
        val names: List<String> =
            query
                .split('&')
                .filter { it.isNotEmpty() }
                .map { it.substringBefore('=').lowercase() }

        companion object {
            fun of(url: String): Address? {
                val withoutFragment = url.substringBefore('#')
                val scheme = withoutFragment.substringBefore("://", "").lowercase()
                if (scheme != "http" && scheme != "https") return null
                val base = withoutFragment.substringBefore('?')
                val query = withoutFragment.substringAfter('?', "")
                val file = base.substringAfter("://").substringAfter('/', "").substringAfterLast('/')
                val extension = if ('.' in file) file.substringAfterLast('.').lowercase() else ""
                return Address(withoutFragment, base, query, extension)
            }
        }
    }
}
