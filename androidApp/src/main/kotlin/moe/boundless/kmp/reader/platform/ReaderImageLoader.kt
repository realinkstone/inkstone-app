package moe.boundless.kmp.reader.platform

import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderBudgets
import okio.Path.Companion.toOkioPath
import java.io.File

/** The size in pixels of the window a reader opens in, which sizes its page cache. */
internal data class ReaderWindowSize(
    val widthPx: Int,
    val heightPx: Int,
)

/** How big the reader's own caches are and where the disk half lives (design 6.3). */
internal data class ReaderCacheSpec(
    val memoryBytes: Long,
    val diskBytes: Long,
) {
    companion object {
        /** Under the cache directory, apart from the covers' `images`, so a 200 page chapter does not fight the 128 MB covers cache. */
        const val DISK_DIRECTORY: String = "reader_pages"

        /** The spec for a window of [window] at [tier]. Coil bounds memory in bytes only, so the budget's picture count is not used. */
        fun of(
            window: ReaderWindowSize,
            sharper: Boolean,
            tier: PerformanceTier,
            diskBytes: Long = ReaderBudgets.READING_CACHE_DEFAULT_BYTES,
        ): ReaderCacheSpec {
            val budget = ReaderBudgets.of(tier).imageCache(window.widthPx, window.heightPx, sharper)
            return ReaderCacheSpec(memoryBytes = budget.bytes, diskBytes = diskBytes)
        }
    }
}

/**
 * The reader's own Coil loader: the app's loader with two caches of its own. It comes from `newBuilder()`, so it keeps the
 * `ImageRef` mapping, the keys and the descramble fetcher, and a scrambled page or a per source header works as for a cover.
 * Both caches are built on first use, on a loader thread, like the app's.
 */
internal fun createReaderImageLoader(
    base: ImageLoader,
    cacheDir: File,
    spec: ReaderCacheSpec,
): ImageLoader =
    base
        .newBuilder()
        .memoryCache { MemoryCache.Builder().maxSizeBytes(spec.memoryBytes).build() }
        .diskCache {
            DiskCache
                .Builder()
                .directory(cacheDir.resolve(ReaderCacheSpec.DISK_DIRECTORY).toOkioPath())
                .maxSizeBytes(spec.diskBytes)
                .build()
        }.build()
