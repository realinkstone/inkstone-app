package moe.boundless.kmp.ui.images

import coil3.intercept.Interceptor
import coil3.key.Keyer
import coil3.request.ImageResult
import coil3.request.Options
import coil3.size.Dimension
import moe.boundless.core.images.ImageRef

/**
 * Files an [ImageRef] under its cache keys before Coil looks in its caches (ADR 0011): the disk key without a size, the
 * memory key with the bucket of the size being drawn. Everything here is a few string operations, so it runs where the
 * request starts and a picture already in memory is drawn without waiting for a thread.
 *
 * The reference is resolved into headers later, by [ImageRefFetcher], only when the bytes are needed: that work reads the
 * saved session and must not run on the main thread, and a cache hit has no use for it. Both keys come from the reference
 * alone, and `ImageRequest.cacheKey` is defined as the same key, so the two agree.
 */
internal object ImageRefInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val ref = chain.request.data as? ImageRef ?: return chain.proceed()
        val size = chain.size
        val keyed =
            chain.request
                .newBuilder()
                .diskCacheKey(diskCacheKey(ref))
                .memoryCacheKey(memoryCacheKey(ref, size.width.pixelsOrNull(), size.height.pixelsOrNull()))
                .build()
        return chain.withRequest(keyed).proceed()
    }

    private fun Dimension.pixelsOrNull(): Int? = if (this is Dimension.Pixels) px else null
}

/** The key Coil falls back to for an [ImageRef] when nothing set one, for example a preload: the same one the disk cache uses. */
internal object ImageRefKeyer : Keyer<ImageRef> {
    override fun key(
        data: ImageRef,
        options: Options,
    ): String = diskCacheKey(data)
}
