package moe.boundless.feature.backup.auto

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.SnapshotNames
import moe.boundless.feature.backup.BackupDirectories
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Instant

/** One automatic backup or safety snapshot on disk. */
public data class Snapshot(
    val fileName: String,
    val path: Path,
    val sizeBytes: Long,
    /** When it was written, read from its name (UTC), or from the file when the name carries none. */
    val createdAtEpochMillis: Long,
)

/**
 * The folder of automatic backups and safety snapshots (backup design 9). Only the app's own files are listed, deleted and pruned,
 * so a file the reader or another app left in the folder is never touched. Blocking: run it on the io dispatcher.
 */
public class SnapshotStore(
    private val directories: BackupDirectories,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    /** The own snapshots, newest first. */
    public fun list(): List<Snapshot> =
        try {
            if (!fileSystem.exists(directories.snapshots)) {
                emptyList()
            } else {
                fileSystem
                    .list(directories.snapshots)
                    .filter { SnapshotNames.isAutoBackupFileName(it.name) }
                    .mapNotNull(::describe)
                    .sortedByDescending { it.fileName }
            }
        } catch (e: IOException) {
            emptyList()
        }

    /** Where the snapshot taken at [epochMillis] goes. */
    public fun pathFor(epochMillis: Long): Path = directories.snapshots / SnapshotNames.autoName(epochMillis)

    /** Deletes the own snapshot named [fileName]. Anything else is refused, and so is a name that is not a plain file name. */
    public fun delete(fileName: String): Outcome<Unit> {
        if (!SnapshotNames.isAutoBackupFileName(fileName) || '/' in fileName || '\\' in fileName) {
            return Outcome.Failure(AppError.InvalidInput("That is not a backup of this app."))
        }
        return try {
            fileSystem.delete(directories.snapshots / fileName, mustExist = false)
            Outcome.Success(Unit)
        } catch (e: IOException) {
            Outcome.Failure(AppError.Storage("The backup could not be deleted."))
        }
    }

    /** Deletes the oldest own snapshots beyond [keep] (0 keeps all of them). Returns how many went. */
    public fun prune(keep: Int): Int {
        val names = list().map { it.fileName }
        var removed = 0
        for (name in SnapshotNames.filesToPrune(names, keep)) if (delete(name) is Outcome.Success) removed++
        return removed
    }

    private fun describe(path: Path): Snapshot? {
        val metadata = fileSystem.metadataOrNull(path)?.takeIf { it.isRegularFile } ?: return null
        val created = timeOf(path.name) ?: metadata.lastModifiedAtMillis ?: 0L
        return Snapshot(path.name, path, metadata.size ?: 0L, created)
    }

    // `boundless-auto-backup-2026-10-22T12-30-45-123.boundlessbk` is UTC with dashes where an ISO time has colons and a dot.
    private fun timeOf(name: String): Long? {
        val stamp = name.removePrefix(PREFIX).substringBefore('.')
        val clock = stamp.substringAfter('T', "").split('-')
        if (clock.size != CLOCK_PARTS) return null
        val iso = "${stamp.substringBefore('T')}T${clock[0]}:${clock[1]}:${clock[2]}.${clock[3]}Z"
        return try {
            Instant.parse(iso).toEpochMilliseconds()
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val PREFIX = "boundless-auto-backup-"
        const val CLOCK_PARTS = 4
    }
}
