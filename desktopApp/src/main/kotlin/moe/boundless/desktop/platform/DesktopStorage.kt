package moe.boundless.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.feature.settings.storage.StorageProbe
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * What the Storage page measures and empties on Windows. The reading cache is the cache folder of the install, where the pictures the
 * app fetched are kept and fetched again when they are missing. Everything else the page counts as "other" is the log and the
 * automatic backups.
 */
internal class DesktopStorageProbe(
    private val paths: DesktopPaths,
) : StorageProbe {
    override suspend fun readingCacheBytes(): Long = withContext(Dispatchers.IO) { Folders.sizeOf(paths.cacheDirectory) }

    override suspend fun otherBytes(): Long =
        withContext(Dispatchers.IO) { Folders.sizeOf(paths.logsDirectory) + Folders.sizeOf(DesktopFolders.snapshots(paths)) }

    override suspend fun clearReadingCache() {
        withContext(Dispatchers.IO) { Folders.empty(paths.cacheDirectory) }
    }
}

/** The folders the data pages add to the ones of [DesktopPaths]. */
internal object DesktopFolders {
    /** Scratch space for backup files being built or opened and for imports being read. Safe to clear when the app is not running. */
    fun scratch(paths: DesktopPaths): Path = paths.dataDirectory.resolve("temp")

    /** Where automatic backups are kept. */
    fun snapshots(paths: DesktopPaths): Path = paths.dataDirectory.resolve("AutoBackups")

    /** Where imported titles are kept. */
    fun imports(paths: DesktopPaths): Path = paths.dataDirectory.resolve("local_imports")
}

/** The size and the emptying of a folder, blocking: call them off the main thread. A file that is gone or locked counts as nothing. */
internal object Folders {
    /** The bytes of every file below [folder], or 0 when it does not exist. */
    fun sizeOf(folder: Path): Long {
        if (!Files.isDirectory(folder)) return 0L
        var total = 0L
        try {
            Files.walkFileTree(
                folder,
                object : SimpleFileVisitor<Path>() {
                    override fun visitFile(
                        file: Path,
                        attrs: BasicFileAttributes,
                    ): FileVisitResult {
                        total += attrs.size()
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(
                        file: Path,
                        exc: IOException,
                    ): FileVisitResult = FileVisitResult.CONTINUE
                },
            )
        } catch (e: IOException) {
            // A folder that vanishes while it is measured is counted as far as it was read.
        }
        return total
    }

    /** Deletes everything below [folder] and keeps the folder itself. A file that is in use stays. */
    fun empty(folder: Path) {
        if (!Files.isDirectory(folder)) return
        try {
            Files.walkFileTree(
                folder,
                object : SimpleFileVisitor<Path>() {
                    override fun visitFile(
                        file: Path,
                        attrs: BasicFileAttributes,
                    ): FileVisitResult {
                        runCatching { Files.deleteIfExists(file) }
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(
                        dir: Path,
                        exc: IOException?,
                    ): FileVisitResult {
                        if (dir != folder) runCatching { Files.deleteIfExists(dir) }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(
                        file: Path,
                        exc: IOException,
                    ): FileVisitResult = FileVisitResult.CONTINUE
                },
            )
        } catch (e: IOException) {
            // The next clear tries again.
        }
    }

    /**
     * Deletes the least recently used files below [folder] until it holds at most four fifths of [limitBytes], when it holds more
     * than [limitBytes]. The caches touch a file when they read it, so the modification time is the time of the last use.
     */
    fun trimTo(
        folder: Path,
        limitBytes: Long,
    ) {
        if (!Files.isDirectory(folder) || sizeOf(folder) <= limitBytes) return
        val files = ArrayList<Pair<Path, BasicFileAttributes>>()
        try {
            Files.walkFileTree(
                folder,
                object : SimpleFileVisitor<Path>() {
                    override fun visitFile(
                        file: Path,
                        attrs: BasicFileAttributes,
                    ): FileVisitResult {
                        files += file to attrs
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(
                        file: Path,
                        exc: IOException,
                    ): FileVisitResult = FileVisitResult.CONTINUE
                },
            )
        } catch (e: IOException) {
            return
        }
        var total = files.sumOf { it.second.size() }
        val target = limitBytes / TRIM_DENOMINATOR * TRIM_NUMERATOR
        for ((file, attrs) in files.sortedBy { it.second.lastModifiedTime().toMillis() }) {
            if (total <= target) break
            if (runCatching { Files.deleteIfExists(file) }.getOrDefault(false)) total -= attrs.size()
        }
    }

    private const val TRIM_NUMERATOR = 4
    private const val TRIM_DENOMINATOR = 5
}
