package moe.boundless.feature.backup.drive

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSets
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.feature.backup.engine.BackupService
import okio.FileSystem
import okio.Path
import kotlin.time.Clock

/** What a restore from Drive changed: the restore summary, or null when the restore reported none. */
public data class DriveRestoreResult(
    val summary: RestoreSummary?,
)

/**
 * A full backup in the reader's own Google Drive app folder: [backUp] writes it, replacing the last one, and [restore] merges it
 * into this device through the same restore as a backup file, so it only ever adds. The file is the ordinary backup of every
 * section, without a password, because the folder is private to this app and this Google account. One lock keeps the two apart,
 * and every temporary file is removed whatever happens.
 */
public class DriveBackupService internal constructor(
    private val backup: BackupService,
    private val store: DriveStore,
    private val workDir: Path,
    private val clock: Clock,
    private val errorLog: ErrorLog,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val localFiles: DriveLocalFiles? = null,
) {
    private val lock = Mutex()
    private var sequence = 0

    /** True when this build can reach Google Drive. */
    public val supported: Boolean get() = store.supported

    public suspend fun account(): DriveAccount? = store.account()

    public suspend fun signIn(): Outcome<DriveAccount> = store.signIn()

    public suspend fun signOut(): Outcome<Unit> = store.signOut()

    /** True when this build keeps imported files (Local Files) and can send them to Drive with the backup. */
    public val canIncludeLocalFiles: Boolean get() = localFiles != null

    /** The titles of Local Files on this device, or null when this build has none. */
    public suspend fun localOnDevice(): LocalFilesSummary? = localFiles?.onDevice()

    /** What Drive holds of Local Files, or null when nothing (or it cannot be read now). */
    public suspend fun localInDrive(): LocalFilesSummary? = localFiles?.inDrive()

    /** Sends the titles of Local Files that changed since the last time, one zip each. [progress] hears which title is going. */
    public suspend fun backUpLocalFiles(progress: (String) -> Unit = {}): Outcome<LocalSyncReport> =
        lock.withLock { localFiles?.backUp(progress) ?: Outcome.Success(LocalSyncReport(0, 0, 0, null)) }

    /** Brings back the titles of Local Files that Drive holds and this device does not have. */
    public suspend fun restoreLocalFiles(progress: (String) -> Unit = {}): Outcome<LocalSyncReport> =
        lock.withLock { localFiles?.restore(progress) ?: Outcome.Success(LocalSyncReport(0, 0, 0, null)) }

    /** The backup in Drive now, or null when there is none. */
    public suspend fun latest(): Outcome<DriveFile?> = store.info(BACKUP_NAME)

    /** Writes a full backup to Drive, replacing the one there. */
    public suspend fun backUp(): Outcome<DriveFile> =
        lock.withLock {
            val target = tempFile()
            try {
                val exported = backup.export(BackupSets.Full, password = null, target = target)
                if (exported is Outcome.Failure) return@withLock exported
                val uploaded = store.upload(target, BACKUP_NAME)
                if (uploaded is Outcome.Failure) {
                    return@withLock Outcome.Failure(AppError.Storage("Could not upload to Google Drive: ${uploaded.error.message}"))
                }
                when (val info = store.info(BACKUP_NAME)) {
                    is Outcome.Failure -> info
                    is Outcome.Success -> Outcome.Success(info.value ?: DriveFile(sizeBytes(target), clock.now().toEpochMilliseconds()))
                }
            } finally {
                discard(target)
            }
        }

    /** Merges the backup in Drive into this device. Fails with NotFound when no backup was made yet. */
    public suspend fun restore(): Outcome<DriveRestoreResult> =
        lock.withLock {
            val target = tempFile()
            try {
                val downloaded = store.download(BACKUP_NAME, target)
                if (downloaded is Outcome.Failure) {
                    return@withLock Outcome.Failure(downloaded.error)
                }
                when (val opened = backup.open(target, password = null)) {
                    is Outcome.Failure -> {
                        opened
                    }

                    is Outcome.Success -> {
                        when (val result = opened.value) {
                            OpenResult.PasswordRequired -> {
                                Outcome.Failure(AppError.InvalidInput(NOT_A_BACKUP))
                            }

                            is OpenResult.Opened -> {
                                try {
                                    val finished =
                                        backup
                                            .restore(result.backup, BackupSets.Full)
                                            .toList()
                                            .filterIsInstance<RestoreProgress.Finished>()
                                            .lastOrNull()
                                    Outcome.Success(DriveRestoreResult(finished?.summary))
                                } finally {
                                    result.backup.close()
                                }
                            }
                        }
                    }
                }
            } finally {
                discard(target)
            }
        }

    private fun sizeBytes(path: Path): Long = fileSystem.metadataOrNull(path)?.size ?: 0L

    private fun tempFile(): Path {
        fileSystem.createDirectories(workDir)
        sequence += 1
        return workDir / "drive-${clock.now().toEpochMilliseconds()}-$sequence.tmp"
    }

    private fun discard(path: Path) {
        try {
            fileSystem.delete(path, mustExist = false)
        } catch (e: okio.IOException) {
            errorLog.record("A temporary Drive file could not be removed: ${e.message ?: e}", LogLevel.Warning)
        }
    }

    /** Names and messages. */
    public companion object {
        /** The file this app keeps in its Drive folder. */
        public const val BACKUP_NAME: String = "boundless-backup.boundlessbk"

        /** What a restore says about a file that is not a Boundless backup. */
        public const val NOT_A_BACKUP: String = "The file in Google Drive is not a backup Inkstone reads."
    }
}
