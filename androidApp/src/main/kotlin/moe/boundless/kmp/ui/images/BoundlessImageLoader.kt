package moe.boundless.kmp.ui.images

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.decode.BitmapFactoryDecoder
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.network.okhttp.asNetworkClient
import coil3.request.allowHardware
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.kmp.reader.comic.PageProgress
import okhttp3.Call
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

/**
 * The app's one Coil image loader (ADR 0011). A cover grid asks for it by being drawn, on the main thread, so nothing that
 * can block is done here: both caches and the HTTP client are built on first use, which is on a loader thread, and
 * [resolver] and [gateway] are asked for only when a picture has to be fetched.
 *
 * - Memory cache: 15 percent of the app's memory class, never above 96 MB. Disk cache: 128 MB in `cacheDir/images`.
 * - One HTTP client of its own, with no cookie jar and no HTTP cache: the headers come from [resolver] and Coil's disk
 *   cache is the cache, so a cover shares a connection pool, a cookie jar and a cache with nothing else.
 * - The disk cache keeps a picture for 30 days whatever its server says about caching ([CoverCacheStrategy]), so a cover from a
 *   host that sends `no-cache` or `no-store` is fetched once and not each time it is shown.
 * - No animated decoder is registered, so an animated picture shows its first frame. No crossfade. Hardware bitmaps on.
 */
internal fun createImageLoader(
    context: Context,
    resolver: () -> ImageRequestResolver,
    gateway: () -> ImageDescrambleGateway,
): ImageLoader {
    val client = lazy { OkHttpClient.Builder().addInterceptor(PageProgress.interceptor).build() }
    val callFactory: () -> Call.Factory = { client.value }
    val dependencies =
        ImageRefFetcherDependencies(
            resolver = lazy(resolver),
            gateway = lazy(gateway),
            client = lazy { client.value.asNetworkClient() },
            network = OkHttpNetworkFetcherFactory(callFactory, cacheStrategy = { CoverCacheStrategy }),
        )
    return ImageLoader
        .Builder(context)
        .components {
            add(ImageRefInterceptor)
            add(ImageRefKeyer, ImageRef::class)
            add(ImageRefFetcherFactory(dependencies), ImageRef::class)
            // A GIF plays: the platform decoder from Android 9, the library's own before it. Everything else decodes as before.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            add(DiskEvictingDecoderFactory(BitmapFactoryDecoder.Factory()))
        }.memoryCache {
            MemoryCache
                .Builder()
                .maxSizeBytes(ImageCacheBudget.memoryBytes(memoryClassMb(context)))
                .build()
        }.diskCache {
            DiskCache
                .Builder()
                .directory(context.cacheDir.resolve(ImageCacheBudget.DISK_DIRECTORY).toOkioPath())
                .maxSizeBytes(ImageCacheBudget.DISK_BYTES)
                .build()
        }.crossfade(false)
        .allowHardware(true)
        // Resolving a reference reads the saved session, so the fetch must never be on the main thread.
        .fetcherCoroutineContext(Dispatchers.IO)
        .build()
}

private fun memoryClassMb(context: Context): Int =
    (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.memoryClass
        ?: ImageCacheBudget.FALLBACK_MEMORY_CLASS_MB
