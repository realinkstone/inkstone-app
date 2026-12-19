package moe.boundless.core.images

import moe.boundless.core.model.parseWebUrl

/**
 * The key rule of every image cache, so Android and Apple file the same picture under the same name and a test can pin it.
 *
 * Scoped to the source, so uninstalling or logging out of one source can drop its pictures without touching another's. The
 * address is normalized so `HTTPS://Cdn.Example.com:443/a.jpg#top` and `https://cdn.example.com/a.jpg` are one entry.
 * Headers are not part of the key: a cookie or user agent changes how a picture is fetched, never which picture it is, and
 * a key that followed them would refetch every cover after a security check was solved.
 */
public object ImageCacheKey {
    private const val VERSION = "img1"
    private const val NO_SOURCE = ""

    /** The key of [ref] without a size. A scrambled picture decodes to different pixels, so it has its own entry. */
    public fun of(ref: ImageRef): String =
        "$VERSION|${ref.sourceId ?: NO_SOURCE}|${normalizeUrl(
            ref.url,
        )}|${if (ref.scrambled) "s" else "p"}${ref.recipe?.let { "|r${it.hashCode()}" } ?: ""}"

    /** [key] for a picture decoded to about [longestSidePx], bucketed by [ImageSizeBuckets] so near sizes share an entry. */
    public fun sized(
        key: String,
        longestSidePx: Int,
    ): String = "$key@${ImageSizeBuckets.bucketFor(longestSidePx)}"

    /**
     * Lower case scheme and host, no default port, no credentials, no fragment, trimmed. An address that is not a plain http
     * or https one keeps its text, minus the fragment, because the key only has to be stable.
     */
    public fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        val parsed = parseWebUrl(trimmed) ?: return trimmed.substringBefore('#')
        val afterScheme = trimmed.substring(trimmed.indexOf("://") + SCHEME_SEPARATOR_LENGTH)
        val restStart = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val rest = if (restStart < 0) "" else afterScheme.substring(restStart)
        return parsed.origin + rest.substringBefore('#')
    }

    private const val SCHEME_SEPARATOR_LENGTH = 3
}

/**
 * The sizes a decoded picture is cached at. A grid asks for the width of its tiles, which differs by a pixel or two between
 * rows, window sizes and devices; rounding up to a step of this ladder keeps one entry per size class instead of dozens.
 * Rounding up, never down, so a cached picture is always at least as sharp as asked.
 */
public object ImageSizeBuckets {
    private val LADDER = intArrayOf(64, 96, 128, 192, 256, 384, 512, 768, 1024, 1536, 2048, 3072, 4096)

    /** The smallest step at or above [longestSidePx]. The largest step for anything bigger, the smallest for 0 or less. */
    public fun bucketFor(longestSidePx: Int): Int = LADDER.firstOrNull { it >= longestSidePx } ?: LADDER.last()
}
