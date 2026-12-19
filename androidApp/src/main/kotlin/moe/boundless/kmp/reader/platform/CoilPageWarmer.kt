package moe.boundless.kmp.reader.platform

import android.content.Context
import coil3.network.HttpException
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import kotlinx.coroutines.CancellationException
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.reader.platform.PageWarmer

/**
 * The [PageWarmer], bound once for the process. On every call it reads the loader of the reader that is open and makes one request
 * on it with the memory cache off both ways and a 1 by 1 size, so the fetch fills the disk entry in `reader_pages`, keeps no picture
 * and evicts none that is on screen; reaching the page later is a disk hit. With no reader open it does nothing and builds nothing.
 */
internal class CoilPageWarmer(
    private val loaders: ReaderLoaders,
    context: Context,
) : PageWarmer {
    private val appContext = context.applicationContext ?: context

    override suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit> {
        val loader = loaders.current ?: return Outcome.Success(Unit)
        // A scrambled page writes nothing to the disk cache (ADR 0016), so a warm would be a download nothing could reuse.
        // This is PageWindow.canWarm, which is internal to the feature module.
        if (ref.scrambled) return Outcome.Success(Unit)
        return try {
            when (val result = loader.execute(request(ref))) {
                is SuccessResult -> Outcome.Success(Unit)
                is ErrorResult -> Outcome.Failure(failureOf(result.throwable))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (
            @Suppress("TooGenericExceptionCaught") failure: Exception,
        ) {
            Outcome.Failure(failureOf(failure))
        }
    }

    private fun request(ref: ImageRef): ImageRequest =
        ImageRequest
            .Builder(appContext)
            .data(ref)
            .size(WARM_SIDE_PX, WARM_SIDE_PX)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .allowHardware(false)
            .build()

    private fun failureOf(error: Throwable): AppError =
        when (error) {
            is HttpException -> AppError.Http(error.response.code, error.message ?: "The page answered ${error.response.code}.")
            else -> AppError.Network(error.message ?: "The page could not be fetched.")
        }

    private companion object {
        const val WARM_SIDE_PX = 1
    }
}
