package moe.boundless.kmp.series.accent

import android.content.Context
import androidx.compose.runtime.Stable
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Dimension
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageRef

/** Where the seed color of a cover comes from. A null answer means the page keeps the app's accent. */
@Stable
internal fun interface CoverSeedSource {
    /** The seed of [cover], or null when it could not be decoded. */
    suspend fun seedOf(cover: ImageRef): Int?

    /** The seed of [cover] when one is already kept, so a page opened again draws with it from its first frame. */
    fun cachedSeed(cover: ImageRef): Int? = null
}

/** The one cache of the process, so a title opened again finds its accent whichever screen asked first. */
internal object SharedCoverSeeds {
    /** The cover seeds kept since the app started, the most recent 60. */
    val cache: CoverSeedCache = CoverSeedCache()
}

/**
 * The seed from a 32 px wide decode of the cover through the app's image loader, so the picture is the one the page shows (the
 * same session, the same disk entry) and the bytes never reach shared code. The answers are kept in a [CoverSeedCache]; a failure
 * is not kept, so the next visit tries again.
 */
internal class AndroidCoverSeeds(
    context: Context,
    private val dispatchers: DispatcherProvider,
    private val cache: CoverSeedCache = SharedCoverSeeds.cache,
) : CoverSeedSource {
    private val appContext = context.applicationContext

    override fun cachedSeed(cover: ImageRef): Int? = cache.get(ImageCacheKey.of(cover))

    override suspend fun seedOf(cover: ImageRef): Int? {
        val key = ImageCacheKey.of(cover)
        cache.get(key)?.let { return it }
        val seed =
            try {
                decode(cover)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // A cover that will not decode keeps the app's accent, as the Flutter extractor does.
                null
            }
        if (seed != null) cache.put(key, seed)
        return seed
    }

    private suspend fun decode(cover: ImageRef): Int? {
        val request =
            ImageRequest
                .Builder(appContext)
                .data(cover)
                .size(Size(CoverSeedMath.DECODE_WIDTH_PX, Dimension.Undefined))
                // The pixels are read back, which a hardware bitmap does not allow.
                .allowHardware(false)
                .build()
        val result = SingletonImageLoader.get(appContext).execute(request) as? SuccessResult ?: return null
        return withContext(dispatchers.default) {
            val bitmap = result.image.toBitmap()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            CoverSeedMath.average(pixels)
        }
    }
}
