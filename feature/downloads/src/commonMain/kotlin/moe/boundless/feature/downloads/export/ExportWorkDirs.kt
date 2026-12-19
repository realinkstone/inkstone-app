package moe.boundless.feature.downloads.export

import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours

/**
 * One folder of its own per export below [root], so two exports at once never touch each other's files. Only a folder
 * older than an hour is cleared (the leftovers of an export the app was closed during). Blocking: call it on the io dispatcher.
 */
internal class ExportWorkDirs(
    private val fileSystem: FileSystem,
    private val root: Path,
    private val nowMillis: () -> Long,
) {
    fun create(): Path {
        deleteStale()
        val dir = root / Random.nextLong().toULong().toString(HEX_RADIX)
        fileSystem.createDirectories(dir)
        return dir
    }

    private fun deleteStale() {
        if (!fileSystem.exists(root)) return
        val limit = nowMillis() - STALE.inWholeMilliseconds
        for (entry in fileSystem.list(root)) {
            val modified = fileSystem.metadataOrNull(entry)?.lastModifiedAtMillis ?: continue
            if (modified >= limit) continue
            try {
                fileSystem.deleteRecursively(entry, mustExist = false)
            } catch (_: IOException) {
                // Already gone.
            }
        }
    }

    private companion object {
        val STALE = 1.hours
        const val HEX_RADIX = 16
    }
}
