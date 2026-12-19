package moe.boundless.feature.backup

import okio.FileSystem
import okio.IOException

/**
 * The files a backup flow leaves in the cache when the app ends before it can clear them: an export written to be shared, which is
 * not encrypted unless the reader chose a password, and the copies of picked files. Called once at launch, when no flow is open.
 */
public object BackupTempFiles {
    private val folders = listOf("backup-share", "backup-import", "import")

    /** Deletes what is in the share and import folders under [directories]. Nothing else, and a failure is ignored. */
    public fun sweep(
        directories: BackupDirectories,
        fileSystem: FileSystem = FileSystem.SYSTEM,
    ) {
        for (name in folders) {
            val folder = directories.cache / name
            try {
                if (fileSystem.exists(folder)) fileSystem.deleteRecursively(folder, mustExist = false)
            } catch (ignored: IOException) {
                // Left for the next launch.
            }
        }
    }
}
