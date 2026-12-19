package moe.boundless.core.images

/**
 * The headers an HTTP client may send for an [ImageRequest], and the response headers the descrambler reads. Android and the
 * desktop both fetch pictures with a JVM client that refuses a bad header outright, so the rule is written once here.
 */
public object RequestHeaders {
    /**
     * The headers to send for [request], less the ones the HTTP client would refuse. A name must be an HTTP token and a value
     * printable ASCII (or a tab): a client throws for anything else, which would fail the whole picture over one header a source
     * declared badly. `Accept-Encoding` is dropped too, because naming it turns off the client's own decompression and the
     * picture would arrive compressed.
     */
    public fun forNetwork(request: ImageRequest): Map<String, String> {
        val kept = LinkedHashMap<String, String>(request.headers.size)
        for ((name, value) in request.headers) {
            val trimmed = value.trim()
            if (isHeaderName(name) && isHeaderValue(trimmed) && !name.equals(ACCEPT_ENCODING, ignoreCase = true)) {
                kept[name] = trimmed
            }
        }
        return kept
    }

    /** A response's headers as the descrambler reads them: one value per name, repeated headers joined as HTTP defines. */
    public fun ofResponse(raw: Map<String, List<String>>): Map<String, String> = raw.mapValues { (_, values) -> values.joinToString(", ") }

    private const val ACCEPT_ENCODING = "Accept-Encoding"
    private const val TOKEN_PUNCTUATION = "!#\$%&'*+-.^_`|~"
    private const val LAST_PRINTABLE = '~'

    private fun isHeaderName(name: String): Boolean = name.isNotEmpty() && name.all { it.isAsciiLetterOrDigit() || it in TOKEN_PUNCTUATION }

    private fun isHeaderValue(value: String): Boolean = value.all { it == '\t' || it in ' '..LAST_PRINTABLE }

    private fun Char.isAsciiLetterOrDigit(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
}
