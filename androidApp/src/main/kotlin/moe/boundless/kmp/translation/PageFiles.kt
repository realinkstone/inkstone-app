package moe.boundless.kmp.translation

import android.content.Context
import coil3.ImageLoader
import coil3.network.NetworkClient
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.kmp.reader.comic.FetchOnlyDecoderFactory
import moe.boundless.kmp.ui.images.diskCacheKey
import moe.boundless.kmp.ui.images.fetchDescrambled
import java.io.File
import java.util.UUID

/**
 * Gives the recognizer a file for a page. A page of the web is fetched into the app's image disk cache first, where it stays for the next
 * time (the fetch goes through the same Coil stack the covers use, so a source's headers and session apply); a downloaded page is already a
 * file; a scrambled page is put back together and written to a temporary file that is deleted when the block ends.
 */
internal class PageFiles(
    context: Context,
    private val imageLoader: () -> ImageLoader,
    private val resolver: () -> ImageRequestResolver,
    private val gateway: () -> ImageDescrambleGateway,
    private val client: Lazy<NetworkClient>,
    private val dispatchers: DispatcherProvider,
) {
    private val appContext = context.applicationContext ?: context
    private val temporary = File(appContext.cacheDir, "translation-pages")

    /** Runs [block] with the path of the picture of [ref]. The file is only valid inside the block. */
    suspend fun <T> with(
        ref: ImageRef,
        block: suspend (String) -> T,
    ): T {
        if (ref.url.startsWith(FILE_PREFIX)) return block(ref.url.removePrefix(FILE_PREFIX))
        if (ref.scrambled) return withScrambled(ref, block)
        val loader = imageLoader()
        val disk = loader.diskCache ?: throw unreadable()
        val key = diskCacheKey(ref)
        var snapshot = withContext(dispatchers.io) { disk.openSnapshot(key) }
        if (snapshot == null) {
            fetch(loader, ref)
            snapshot = withContext(dispatchers.io) { disk.openSnapshot(key) } ?: throw unreadable()
        }
        return snapshot.use { block(it.data.toString()) }
    }

    private suspend fun <T> withScrambled(
        ref: ImageRef,
        block: suspend (String) -> T,
    ): T {
        val bytes = withContext(dispatchers.io) { fetchDescrambled(client.value, resolver().resolve(ref), gateway()) }
        val file =
            withContext(dispatchers.io) {
                temporary.mkdirs()
                File(temporary, UUID.randomUUID().toString()).also { it.writeBytes(bytes) }
            }
        try {
            return block(file.path)
        } finally {
            withContext(dispatchers.io) { file.delete() }
        }
    }

    // The bytes arrive in the disk cache and are not decoded.
    private suspend fun fetch(
        loader: ImageLoader,
        ref: ImageRef,
    ) {
        val request =
            ImageRequest
                .Builder(appContext)
                .data(ref)
                .size(1, 1)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .decoderFactory(FetchOnlyDecoderFactory)
                .build()
        val result = loader.execute(request)
        if (result is ErrorResult) throw result.throwable
    }

    private fun unreadable() = TranslationException("failed", "Could not read this page image.")

    private companion object {
        const val FILE_PREFIX = "file://"
    }
}
