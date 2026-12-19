package moe.boundless.data.sources.descramble

import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome

internal const val DECODE_FAILED = "Failed to decode image for tile descrambling"
internal const val ENCODE_FAILED = "The descrambled image could not be encoded."

internal const val JPEG_QUALITY = 90

/**
 * [ImageDescrambler] over the platform's [codec]. The work is CPU bound and holds the whole picture, so it runs on the
 * default dispatcher, and it checks for cancellation between decode, shuffle and encode so a call that was given up
 * does not finish a picture nobody wants. With neither layer's headers the same array comes back.
 */
internal class DefaultImageDescrambler(
    private val codec: RasterCodec,
    private val dispatchers: DispatcherProvider,
) : ImageDescrambler {
    override suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String?,
    ): Outcome<ByteArray> =
        withContext(dispatchers.default) {
            if (recipe != null) {
                val parsed = DescrambleRecipe.parse(recipe) ?: return@withContext Outcome.Failure(AppError.Parse(RECIPE_UNREADABLE))
                return@withContext RecipeDescrambler.apply(bytes, parsed, codec)
            }
            val request = readDescrambleHeaders(headers)
            val encoding = request.encoding
            val decoded = if (encoding == null) bytes else decodeEncodedBytes(bytes, encoding.seed, encoding.length, encoding.algo)
            val scramble = request.scramble ?: return@withContext Outcome.Success(decoded)
            ensureActive()
            val raster = codec.decode(decoded) ?: return@withContext Outcome.Failure(AppError.Parse(DECODE_FAILED))
            ensureActive()
            when (val shuffled = descrambleTiles(raster, scramble.seed, scramble.useXorshift)) {
                is Outcome.Failure -> {
                    shuffled
                }

                is Outcome.Success -> {
                    ensureActive()
                    codec
                        .encodeJpeg(shuffled.value, JPEG_QUALITY)
                        ?.let { Outcome.Success(it) }
                        ?: Outcome.Failure(AppError.Parse(ENCODE_FAILED))
                }
            }
        }
}
