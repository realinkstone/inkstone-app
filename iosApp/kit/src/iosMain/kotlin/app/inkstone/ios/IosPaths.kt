package app.inkstone.ios

import kotlinx.cinterop.ExperimentalForeignApi
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/**
 * Where the app keeps its files. Downloads and backups go in Documents, which the Files app shows; the reading cache goes in Caches,
 * which iOS may empty when space runs low; everything else stays in Application Support.
 */
internal object IosPaths {
    val documents: Path by lazy { folder(NSDocumentDirectory) }
    val support: Path by lazy { folder(NSApplicationSupportDirectory) }
    val caches: Path by lazy { folder(NSCachesDirectory) }

    val downloads: Path get() = made(documents / "Downloads")
    val backups: Path get() = made(documents / "Backups")
    val imports: Path get() = made(documents / "Imports")
    val scratch: Path get() = made(caches / "temp")
    val images: Path get() = made(caches / "images")
    val readerPages: Path get() = made(caches / "reader_pages")

    @OptIn(ExperimentalForeignApi::class)
    private fun folder(kind: NSSearchPathDirectory): Path {
        val url =
            checkNotNull(
                NSFileManager.defaultManager.URLForDirectory(
                    directory = kind,
                    inDomain = NSUserDomainMask,
                    appropriateForURL = null,
                    create = true,
                    error = null,
                ),
            )
        return checkNotNull(url.path).toPath()
    }

    private fun made(path: Path): Path {
        FileSystem.SYSTEM.createDirectories(path)
        return path
    }
}
