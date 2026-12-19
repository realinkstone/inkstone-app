package moe.boundless.kmp.storage

import android.content.Context
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.feature.settings.storage.StorageProbe
import moe.boundless.kmp.reader.platform.ReaderCacheSpec
import moe.boundless.kmp.reader.platform.ReaderLoaders
import moe.boundless.kmp.ui.images.ImageCacheBudget
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.File

/** What the Storage page measures and empties on Android: the two picture caches below the cache folder, and the app's own files. */
internal val androidStorageModule =
    module {
        single<StorageProbe> { AndroidStorageProbe(androidContext(), get(), getOrNull()) }
    }

internal class AndroidStorageProbe(
    private val context: Context,
    private val readers: ReaderLoaders,
    private val upscaler: UpscaleService?,
) : StorageProbe {
    override suspend fun readingCacheBytes(): Long = withContext(Dispatchers.IO) { cacheFolders().sumOf { sizeOf(it) } }

    override suspend fun otherBytes(): Long = withContext(Dispatchers.IO) { OTHER_FOLDERS.sumOf { sizeOf(File(context.filesDir, it)) } }

    override suspend fun clearReadingCache() {
        withContext(Dispatchers.IO) {
            // The sharper copies of covers and pages are pictures too: each is made again the next time it is shown.
            upscaler?.clearCache()
            val covers = SingletonImageLoader.get(context)
            covers.memoryCache?.clear()
            covers.diskCache?.clear()
            // A reader that is open holds its cache; emptying it through the loader keeps the cache's index right.
            val open = readers.current
            if (open != null) {
                open.memoryCache?.clear()
                open.diskCache?.clear()
            } else {
                File(context.cacheDir, ReaderCacheSpec.DISK_DIRECTORY).deleteRecursively()
            }
        }
    }

    private fun cacheFolders(): List<File> =
        listOf(
            File(context.cacheDir, ImageCacheBudget.DISK_DIRECTORY),
            File(context.cacheDir, ReaderCacheSpec.DISK_DIRECTORY),
            File(context.cacheDir, UPSCALE_DIRECTORY),
        )

    private fun sizeOf(folder: File): Long = folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private companion object {
        /** The log, and the automatic backups. */
        val OTHER_FOLDERS = listOf("logs", "AutoBackups")

        /** Where the upscaler keeps its results, under the cache folder. */
        const val UPSCALE_DIRECTORY = "upscale"
    }
}
