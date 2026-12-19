package moe.boundless.core.images

/**
 * What a platform loader sends for one [ImageRef]: exactly the address and headers to use, whether the body needs the
 * descrambler first, and the key its caches file the decoded picture under.
 */
public data class ImageRequest(
    val url: String,
    /** Every header to send, the session's `Cookie` and `User-Agent` included. Names compare ignoring case. */
    val headers: Map<String, String>,
    /** True when the body is scrambled: fetch the bytes, hand them to the [ImageDescrambleGateway], then decode. */
    val descramble: Boolean,
    /** The page's recipe for the descrambler, or null to read the response headers as before. */
    val recipe: String? = null,
    /** The key of the memory and disk caches before the size is added, see [ImageCacheKey]. */
    val cacheKey: String,
)
