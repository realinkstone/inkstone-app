package moe.boundless.kmp.ui.images

import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequest
import moe.boundless.core.images.RequestHeaders

// The pure part of the image loader: what a reference and a resolved request turn into, kept free of Coil so a JVM test
// pins it. The Coil classes that use these are thin.

/** The disk cache holds the bytes as the server sent them, whatever size is drawn, so its key has no size (ADR 0011). */
internal fun diskCacheKey(ref: ImageRef): String = ImageCacheKey.of(ref)

/** The memory cache holds a decoded picture, so its key carries the size bucket of the longest side drawn. */
internal fun memoryCacheKey(
    ref: ImageRef,
    widthPx: Int?,
    heightPx: Int?,
): String = ImageCacheKey.sized(ImageCacheKey.of(ref), longestSidePx(widthPx, heightPx))

/**
 * The longest side of the size asked for. A side that is not fixed is left out, and a size with neither fixed is as big as
 * the largest bucket, so it never shares an entry with a small one.
 */
internal fun longestSidePx(
    widthPx: Int?,
    heightPx: Int?,
): Int =
    when {
        widthPx != null && heightPx != null -> maxOf(widthPx, heightPx)
        widthPx != null -> widthPx
        heightPx != null -> heightPx
        else -> Int.MAX_VALUE
    }

/** The headers to send for [request], less the ones the HTTP client would refuse: the rule is shared with the desktop app. */
internal fun networkHeaders(request: ImageRequest): Map<String, String> = RequestHeaders.forNetwork(request)

/** A response's headers as the descrambler reads them: one value per name, repeated headers joined as HTTP defines. */
internal fun responseHeaders(raw: Map<String, List<String>>): Map<String, String> = RequestHeaders.ofResponse(raw)
