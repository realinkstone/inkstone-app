package moe.boundless.feature.backup.engine

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestorePreview
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.data.backup.open.BackupOpener
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.feature.backup.BackupDirectories
import okio.Path

/** [BackupService] over the exporter, the opener and the restore engine. File and database work runs on the io dispatcher. */
internal class DefaultBackupService(
    private val exporter: BackupExporter,
    private val opener: BackupOpener,
    private val restore: RestoreEngine,
    private val directories: BackupDirectories,
    private val dispatchers: DispatcherProvider,
) : BackupService {
    override suspend fun export(
        sections: Set<BackupSectionId>,
        password: String?,
        target: Path,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ExportedBackup> =
        withContext(dispatchers.io) {
            Breadcrumbs.note("Backup: writing ${sections.size} sections")
            exporter.export(sections, password, target, onProgress)
        }

    override suspend fun open(
        file: Path,
        password: String?,
    ): Outcome<OpenResult> = withContext(dispatchers.io) { opener.open(file, password, directories.cache / WORK_DIRECTORY) { isActive } }

    override suspend fun preview(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Outcome<RestorePreview> = restore.preview(backup, selection)

    override fun restore(
        backup: OpenedBackup,
        selection: Set<BackupSectionId>,
    ): Flow<RestoreProgress> {
        Breadcrumbs.note("Backup: restoring ${selection.size} sections")
        return restore.restore(backup, selection)
    }

    private companion object {
        const val WORK_DIRECTORY = "backup-open"
    }
}
