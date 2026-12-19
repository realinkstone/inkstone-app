package moe.boundless.feature.backup.engine

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestorePreview
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import okio.Path

/**
 * Writes, opens, previews and restores backups (backup design 5 and 6). Nothing here knows a platform: a file is an
 * `okio.Path`, a password is text and a picker or a share sheet is somebody else's. Every call runs its file and database work
 * off the caller's thread and leaves no temporary file behind after a failure or a cancellation.
 */
public interface BackupService {
    /**
     * Writes a backup of [sections] to [target], atomically (a failure leaves no file). Other Settings has no checkbox and is
     * written whenever anything is, so [sections] need not name it. With a [password] the file is the encrypted container,
     * without one it is plain gzip. [onProgress] gets the steps done and the steps in all.
     */
    public suspend fun export(
        sections: Set<BackupSectionId>,
        password: String?,
        target: Path,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Outcome<ExportedBackup>

    /** Opens the file the reader picked. A file that is encrypted answers `PasswordRequired` until [password] is given. */
    public suspend fun open(
        file: Path,
        password: String?,
    ): Outcome<OpenResult>

    /** What restoring [selection] would do now, without writing. Read only. */
    public suspend fun preview(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Outcome<RestorePreview>

    /**
     * Restores [selection] into this device, merging and never deleting. Cold: it runs when collected and cancelling the
     * collector rolls back the section in progress. Sections are independent, so one that fails does not stop the next.
     */
    public fun restore(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Flow<RestoreProgress>
}

/** What an export wrote. */
public data class ExportedBackup(
    val path: Path,
    /** The sections whose records or settings are in the file. */
    val sections: Set<BackupSectionId>,
    val sizeBytes: Long,
    /** Titles in the file. */
    val titles: Int,
    /** History rows in the file. */
    val historyRows: Int,
)
