package moe.boundless.kmp.ui.images

import coil3.ImageLoader
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Wraps a Coil decoder so that bytes which cannot be decoded are not kept (ADR 0011). A picture that failed to decode is
 * almost always a truncated or corrupt download, and without this it would fail the same way until the cache expired. A
 * network failure never gets here, because it happens before a decoder exists, so a fetch that fails keeps its entry; and
 * a decode that is cancelled because the picture scrolled away is not a failure either.
 */
internal class DiskEvictingDecoder(
    private val delegate: Decoder,
    private val diskCacheKey: String?,
    private val evict: (String) -> Unit,
) : Decoder {
    override suspend fun decode(): DecodeResult? =
        try {
            delegate.decode()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            diskCacheKey?.let(::evictQuietly)
            throw failure
        }

    // A cache that cannot drop the entry must not hide why the decode failed.
    private fun evictQuietly(key: String) {
        try {
            evict(key)
        } catch (ignored: IOException) {
            // Nothing to do: the next failure tries again.
        }
    }
}

/** Gives every decoder [delegate] makes the eviction above, taking the entry out of the loader's own disk cache. */
internal class DiskEvictingDecoderFactory(
    private val delegate: Decoder.Factory,
) : Decoder.Factory {
    override fun create(
        result: SourceFetchResult,
        options: Options,
        imageLoader: ImageLoader,
    ): Decoder? =
        delegate.create(result, options, imageLoader)?.let { decoder ->
            DiskEvictingDecoder(decoder, options.diskCacheKey) { key -> imageLoader.diskCache?.remove(key) }
        }
}
