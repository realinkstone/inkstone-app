package moe.boundless.feature.backup.screen

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.core.model.backup.BackupScheduleSettings
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.feature.backup.auto.Snapshot

/** One checkbox of the export dialog. */
public data class ExportGroupRow(
    val section: BackupSectionId,
    val label: String,
    val selected: Boolean,
    /** The build cannot write the section (downloads), so the box is off and cannot be turned on. */
    val unavailable: Boolean,
)

/** Whether a section of an opened file can be restored, and what it would do. */
public enum class RestoreAvailability {
    /** The file holds it and this build can apply it. */
    Available,

    /** The file does not hold it. */
    NotInFile,

    /** The file holds it but this build cannot apply it. */
    Unavailable,
}

/** One row of the restore dialog. */
public data class RestoreRow(
    val section: BackupSectionId,
    val label: String,
    val availability: RestoreAvailability,
    val selected: Boolean,
    /** What restoring the section does now. Null while the preview is read, and for a section that is not available. */
    val preview: SectionPreview?,
)

/** How far one section of a running restore is. */
public enum class RunPhase {
    Waiting,
    Running,
    Done,
    Failed,
    Skipped,
    Cancelled,
}

/** One row of the running and result sheet. */
public data class RunRow(
    val section: BackupSectionId,
    val label: String,
    val phase: RunPhase,
    val done: Int,
    val total: Int,
    val result: SectionResult?,
)

/** The operation in front of the reader. Each case is one screen or sheet. */
public sealed interface BackupFlow {
    /** Nothing is open. */
    public data object Idle : BackupFlow

    /** The export dialog: which groups to write. */
    public data class ChoosingExport(
        val groups: List<ExportGroupRow>,
    ) : BackupFlow

    /** The export asks for an optional password. An empty answer writes a plain file. */
    public data object AskingExportPassword : BackupFlow

    /** The file is being written. */
    public data class Exporting(
        val done: Int,
        val total: Int,
    ) : BackupFlow

    /** A file is being opened and read. */
    public data object Opening : BackupFlow

    /** The file is encrypted. [wrong] says the last password failed; [unlocking] that a derivation is running. */
    public data class AskingPassword(
        val wrong: Boolean,
        val unlocking: Boolean,
    ) : BackupFlow

    /** The restore dialog: the sections of the file with their counts. */
    public data class ChoosingRestore(
        val origin: BackupOrigin,
        val exportedAtEpochMillis: Long?,
        val rows: List<RestoreRow>,
        val notes: List<String>,
        /** A safety snapshot is written first. */
        val safetySnapshot: Boolean,
        /** Repositories and sources the restore will fetch, so the reader knows before confirming. */
        val fetches: Int,
        val isReadingPreview: Boolean,
    ) : BackupFlow {
        /** Whether the button can act: a section is chosen and the preview was read. */
        val canRestore: Boolean get() = !isReadingPreview && rows.any { it.selected && it.availability == RestoreAvailability.Available }
    }

    /** The safety snapshot could not be written: continue anyway or cancel. */
    public data class SnapshotFailed(
        val message: String,
    ) : BackupFlow

    /** The restore is running. */
    public data class Restoring(
        val rows: List<RunRow>,
        val cancelling: Boolean,
    ) : BackupFlow

    /** The restore ended. */
    public data class Finished(
        val summary: RestoreSummary,
        val rows: List<RunRow>,
    ) : BackupFlow
}

/** What the platform is asked to do with a file. The view performs it and sends `RequestHandled(id)`. */
public sealed interface BackupRequest {
    /** Unique for a request. Not called `id`: the Apple export names a protocol member by its type, and `id` is the Reading settings rows' name. */
    public val requestId: Long

    /** Offers the file at [path] to the reader to save or share, under [name]. */
    public data class ShareFile(
        override val requestId: Long,
        val path: String,
        val name: String,
    ) : BackupRequest
}

/** One snapshot of the history list. */
public data class SnapshotRow(
    val fileName: String,
    val sizeBytes: Long,
    val createdAtEpochMillis: Long,
)

/** Everything the Backup page shows. */
public data class BackupUiState(
    val isLoaded: Boolean = false,
    val schedule: BackupScheduleSettings = BackupScheduleSettings(),
    val intervalChoices: List<Int> = BackupScheduleSettings.OFFERED_INTERVAL_HOURS,
    val keepChoices: List<Int> = BackupScheduleSettings.OFFERED_KEEP_COUNTS,
    val snapshots: List<SnapshotRow> = emptyList(),
    val snapshotsLoaded: Boolean = false,
    val flow: BackupFlow = BackupFlow.Idle,
    val request: BackupRequest? = null,
    val message: UserMessage? = null,
)

/** What the reader can do on the Backup page. */
public sealed interface BackupEvent {
    public data class SetAutoBackup(
        val enabled: Boolean,
    ) : BackupEvent

    public data class SetInterval(
        val hours: Int,
    ) : BackupEvent

    public data class SetKeep(
        val count: Int,
    ) : BackupEvent

    public data class SetSafetySnapshot(
        val enabled: Boolean,
    ) : BackupEvent

    /** Backs up now, as an automatic backup would. */
    public data object BackUpNow : BackupEvent

    /** Opens the export dialog. */
    public data object StartExport : BackupEvent

    public data class ToggleExportGroup(
        val section: BackupSectionId,
    ) : BackupEvent

    public data class SetExportAll(
        val selected: Boolean,
    ) : BackupEvent

    /** The groups are chosen: asks for the optional password. */
    public data object ContinueExport : BackupEvent

    /** Writes the file. A null or empty [password] writes a plain one. */
    public data class ConfirmExport(
        val password: String?,
    ) : BackupEvent

    /** The reader picked a file; the view copied it to [path] inside the app's cache. */
    public data class FilePicked(
        val path: String,
    ) : BackupEvent

    public data class PasswordEntered(
        val password: String,
    ) : BackupEvent

    public data class ToggleRestoreSection(
        val section: BackupSectionId,
    ) : BackupEvent

    public data class SetRestoreAll(
        val selected: Boolean,
    ) : BackupEvent

    public data object ConfirmRestore : BackupEvent

    /** The safety snapshot failed and the reader wants to go on. */
    public data object RestoreWithoutSnapshot : BackupEvent

    /** Closes the flow in front, or stops a running restore. */
    public data object Cancel : BackupEvent

    /** Closes the result sheet. */
    public data object DismissResult : BackupEvent

    public data class RestoreSnapshot(
        val fileName: String,
    ) : BackupEvent

    public data class DeleteSnapshot(
        val fileName: String,
    ) : BackupEvent

    public data class RequestHandled(
        val id: Long,
    ) : BackupEvent

    public data class MessageShown(
        val id: Long,
    ) : BackupEvent
}
