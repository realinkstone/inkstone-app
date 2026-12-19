package moe.boundless.feature.backup.screen

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.RestoreProgress
import moe.boundless.core.model.backup.RestoreSummary
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.core.preferences.backup.BackupSchedulePreferences
import moe.boundless.data.backup.format.PayloadKeys
import moe.boundless.data.backup.open.OpenResult
import moe.boundless.data.backup.open.OpenedBackup
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.auto.AutoBackupRunner
import moe.boundless.feature.backup.auto.SnapshotStore
import moe.boundless.feature.backup.engine.BackupService
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import kotlin.time.Clock

/**
 * State holder of the Backup page (backup design 10): export, import and restore as one flow, the Automatic Backup settings and the
 * history of snapshots. The page keeps one operation in front at a time ([BackupFlow]); a file the platform picked or asked to be
 * shared is a path the holder reads and a request the platform performs. The sentences it authors are English, like the update check.
 */
public class BackupViewModel internal constructor(
    private val service: BackupService,
    private val runner: AutoBackupRunner,
    private val store: SnapshotStore,
    private val schedule: BackupSchedulePreferences,
    private val directories: BackupDirectories,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ScreenViewModel<BackupUiState, BackupEvent>() {
    private val mutableState = MutableStateFlow(BackupUiState())
    override val state: StateFlow<BackupUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var job: Job? = null
    private var opened: OpenedBackup? = null

    // The file in play: a copy the picker made (deleted when the flow ends) or a snapshot (kept).
    private var openedFile: Path? = null
    private var ownsOpenedFile = false
    private var exportSelection: Set<BackupSectionId> = emptySet()
    private val shared = mutableSetOf<Path>()

    init {
        viewModelScope.launch(dispatchers.default) {
            schedule.settings.collect { settings ->
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        schedule = settings,
                        intervalChoices = settings.intervalChoices(),
                        keepChoices = settings.keepChoices(),
                    )
                }
            }
        }
        viewModelScope.launch(dispatchers.default) { refreshSnapshots() }
    }

    override fun onEvent(event: BackupEvent) {
        when (event) {
            is BackupEvent.SetAutoBackup -> edit { it.copy(enabled = event.enabled) }
            is BackupEvent.SetInterval -> edit { it.copy(intervalHours = event.hours) }
            is BackupEvent.SetKeep -> setKeep(event.count)
            is BackupEvent.SetSafetySnapshot -> edit { it.copy(safetySnapshot = event.enabled) }
            BackupEvent.BackUpNow -> backUpNow()
            BackupEvent.StartExport -> startExport()
            is BackupEvent.ToggleExportGroup -> toggleExport(event.section)
            is BackupEvent.SetExportAll -> setExportAll(event.selected)
            BackupEvent.ContinueExport -> continueExport()
            is BackupEvent.ConfirmExport -> export(event.password)
            is BackupEvent.FilePicked -> open(event.path.toPath(), password = null, ownsFile = true)
            is BackupEvent.PasswordEntered -> unlock(event.password)
            is BackupEvent.ToggleRestoreSection -> toggleRestore(event.section)
            is BackupEvent.SetRestoreAll -> setRestoreAll(event.selected)
            BackupEvent.ConfirmRestore -> confirmRestore()
            BackupEvent.RestoreWithoutSnapshot -> startRestore()
            BackupEvent.Cancel -> cancel()
            BackupEvent.DismissResult -> setFlow(BackupFlow.Idle)
            is BackupEvent.RestoreSnapshot -> open(directories.snapshots / event.fileName, password = null, ownsFile = false)
            is BackupEvent.DeleteSnapshot -> deleteSnapshot(event.fileName)
            is BackupEvent.RequestHandled -> requestHandled(event.id)
            is BackupEvent.MessageShown -> mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
        }
    }

    override fun onCleared() {
        closeOpened(deleteFile = true)
        shared.toList().forEach { discard(it) }
        shared.clear()
        super.onCleared()
    }

    // A shared file is plain, so it does not stay in the cache. A share sheet reads it only when a target is picked, so it goes after
    // a while, or with the page, and a launch sweeps what a dead process left.
    private fun requestHandled(id: Long) {
        val handled = mutableState.value.request
        mutableState.update { if (it.request?.requestId == id) it.copy(request = null) else it }
        if (handled is BackupRequest.ShareFile && handled.requestId == id) {
            val path = handled.path.toPath()
            shared += path
            viewModelScope.launch(dispatchers.io) {
                delay(SHARE_KEEP_MILLIS)
                discard(path)
                shared -= path
            }
        }
    }

    // Settings

    private fun edit(
        change: (moe.boundless.core.model.backup.BackupScheduleSettings) -> moe.boundless.core.model.backup.BackupScheduleSettings,
    ) {
        viewModelScope.launch(dispatchers.default) { schedule.update(change) }
    }

    private fun setKeep(count: Int) {
        viewModelScope.launch(dispatchers.default) {
            schedule.update { it.copy(keepCount = count) }
            withContext(dispatchers.io) { store.prune(count) }
            refreshSnapshots()
        }
    }

    private fun backUpNow() {
        if (job?.isActive == true) return
        job =
            viewModelScope.launch(dispatchers.default) {
                when (val result = runner.runNow()) {
                    is Outcome.Success -> tell("Backup saved.")
                    is Outcome.Failure -> tell(result.error.message, isError = true)
                }
                refreshSnapshots()
            }
    }

    // Snapshots

    private suspend fun refreshSnapshots() {
        val rows = withContext(dispatchers.io) { store.list() }.map { SnapshotRow(it.fileName, it.sizeBytes, it.createdAtEpochMillis) }
        mutableState.update { it.copy(snapshots = rows, snapshotsLoaded = true) }
    }

    private fun deleteSnapshot(fileName: String) {
        viewModelScope.launch(dispatchers.default) {
            when (val result = withContext(dispatchers.io) { store.delete(fileName) }) {
                is Outcome.Failure -> tell(result.error.message, isError = true)
                is Outcome.Success -> Unit
            }
            refreshSnapshots()
        }
    }

    // Export

    private fun startExport() {
        if (mutableState.value.flow != BackupFlow.Idle) return
        val groups =
            BackupSections.exportGroups.map {
                val unavailable = it.id in BackupSections.unavailable
                ExportGroupRow(it.id, it.label, selected = !unavailable, unavailable = unavailable)
            }
        setFlow(BackupFlow.ChoosingExport(groups))
    }

    private fun toggleExport(section: BackupSectionId) =
        updateExport { rows ->
            rows.map {
                if (it.section == section &&
                    !it.unavailable
                ) {
                    it.copy(selected = !it.selected)
                } else {
                    it
                }
            }
        }

    private fun setExportAll(selected: Boolean) =
        updateExport { rows -> rows.map { if (it.unavailable) it else it.copy(selected = selected) } }

    private fun updateExport(change: (List<ExportGroupRow>) -> List<ExportGroupRow>) {
        mutableState.update {
            val flow = it.flow as? BackupFlow.ChoosingExport ?: return@update it
            it.copy(flow = BackupFlow.ChoosingExport(change(flow.groups)))
        }
    }

    private fun continueExport() {
        val flow = mutableState.value.flow as? BackupFlow.ChoosingExport ?: return
        val chosen =
            flow.groups
                .filter { it.selected }
                .map { it.section }
                .toSet()
        if (chosen.isEmpty()) return
        exportSelection = chosen
        setFlow(BackupFlow.AskingExportPassword)
    }

    private fun export(password: String?) {
        if (mutableState.value.flow !is BackupFlow.AskingExportPassword) return
        val secret = password?.takeIf { it.isNotEmpty() }
        setFlow(BackupFlow.Exporting(0, 1))
        job =
            viewModelScope.launch(dispatchers.default) {
                val name = "inkstone-backup-${clock.now().toLocalDateTime(
                    zone(),
                ).date}.${moe.boundless.core.model.backup.SnapshotNames.EXTENSION}"
                val target = directories.cache / SHARE_DIRECTORY / name
                val result =
                    try {
                        service.export(exportSelection, secret, target) { done, total ->
                            mutableState.update {
                                if (it.flow is BackupFlow.Exporting) {
                                    it.copy(
                                        flow = BackupFlow.Exporting(done, total),
                                    )
                                } else {
                                    it
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        withContext(dispatchers.io) { discard(target) }
                        throw e
                    }
                when (result) {
                    is Outcome.Success -> {
                        mutableState.update {
                            it.copy(flow = BackupFlow.Idle, request = BackupRequest.ShareFile(ids.next(), target.toString(), name))
                        }
                    }

                    is Outcome.Failure -> {
                        setFlow(BackupFlow.Idle)
                        tell(result.error.message, isError = true)
                    }
                }
            }
    }

    // Import

    private fun open(
        file: Path,
        password: String?,
        ownsFile: Boolean,
    ) {
        if (mutableState.value.flow != BackupFlow.Idle && mutableState.value.flow !is BackupFlow.AskingPassword) return
        openedFile = file
        ownsOpenedFile = ownsFile
        if (password == null) setFlow(BackupFlow.Opening)
        job =
            viewModelScope.launch(dispatchers.default) {
                when (val result = service.open(file, password)) {
                    is Outcome.Failure -> {
                        failOpen(result.error, wasUnlocking = password != null)
                    }

                    is Outcome.Success -> {
                        when (val value = result.value) {
                            OpenResult.PasswordRequired -> setFlow(BackupFlow.AskingPassword(wrong = false, unlocking = false))
                            is OpenResult.Opened -> choose(value.backup)
                        }
                    }
                }
            }
    }

    private fun unlock(password: String) {
        val file = openedFile ?: return
        if (mutableState.value.flow !is BackupFlow.AskingPassword) return
        setFlow(BackupFlow.AskingPassword(wrong = false, unlocking = true))
        open(file, password, ownsOpenedFile)
    }

    // A wrong password keeps the prompt open with the sentence; every other failure ends the flow.
    private fun failOpen(
        error: AppError,
        wasUnlocking: Boolean,
    ) {
        if (wasUnlocking && error is AppError.InvalidInput && error.message.startsWith(WRONG_PASSWORD_START)) {
            setFlow(BackupFlow.AskingPassword(wrong = true, unlocking = false))
            return
        }
        closeOpened(deleteFile = true)
        setFlow(BackupFlow.Idle)
        tell(error.message, isError = true)
    }

    private suspend fun choose(backup: OpenedBackup) {
        opened?.close()
        opened = backup
        val contents = backup.inventory.contents
        val present = BackupSections.presentIn(contents).toSet()
        val rows =
            BackupSections.all.map { section ->
                val availability =
                    when {
                        section.id in BackupSections.unavailable && section.id in present -> RestoreAvailability.Unavailable
                        section.id !in present -> RestoreAvailability.NotInFile
                        else -> RestoreAvailability.Available
                    }
                RestoreRow(
                    section.id,
                    section.label,
                    availability,
                    selected = availability == RestoreAvailability.Available,
                    preview = null,
                )
            }
        val snapshotOn = schedule.settings.first().safetySnapshot
        val fetches = (contents.payloadSizes[PayloadKeys.EXTENSION_IDS] ?: 0) + (contents.payloadSizes[PayloadKeys.REPOS] ?: 0)
        setFlow(
            BackupFlow.ChoosingRestore(
                origin = backup.origin,
                exportedAtEpochMillis = backup.header.exportedAtEpochMillis,
                rows = rows,
                notes = backup.notes,
                safetySnapshot = snapshotOn,
                fetches = fetches,
                isReadingPreview = true,
            ),
        )
        val available = rows.filter { it.availability == RestoreAvailability.Available }.map { it.section }.toSet()
        when (val preview = service.preview(backup, available)) {
            is Outcome.Failure -> {
                closeOpened(deleteFile = true)
                setFlow(BackupFlow.Idle)
                tell(preview.error.message, isError = true)
            }

            is Outcome.Success -> {
                mutableState.update {
                    val flow = it.flow as? BackupFlow.ChoosingRestore ?: return@update it
                    it.copy(
                        flow =
                            flow.copy(
                                rows =
                                    flow.rows.map { row ->
                                        row.copy(preview = preview.value[row.section])
                                    },
                                isReadingPreview = false,
                            ),
                    )
                }
            }
        }
    }

    private fun toggleRestore(section: BackupSectionId) =
        updateRestore { rows ->
            rows.map {
                if (it.section == section &&
                    it.availability == RestoreAvailability.Available
                ) {
                    it.copy(selected = !it.selected)
                } else {
                    it
                }
            }
        }

    private fun setRestoreAll(selected: Boolean) =
        updateRestore { rows ->
            rows.map {
                if (it.availability ==
                    RestoreAvailability.Available
                ) {
                    it.copy(selected = selected)
                } else {
                    it
                }
            }
        }

    private fun updateRestore(change: (List<RestoreRow>) -> List<RestoreRow>) {
        mutableState.update {
            val flow = it.flow as? BackupFlow.ChoosingRestore ?: return@update it
            it.copy(flow = flow.copy(rows = change(flow.rows)))
        }
    }

    // Restore

    private fun confirmRestore() {
        val flow = mutableState.value.flow as? BackupFlow.ChoosingRestore ?: return
        if (!flow.canRestore) return
        if (!flow.safetySnapshot) {
            startRestore()
            return
        }
        viewModelScope.launch(dispatchers.default) {
            when (val snapshot = runner.safetySnapshot()) {
                is Outcome.Success -> {
                    refreshSnapshots()
                    startRestore()
                }

                is Outcome.Failure -> {
                    setFlow(BackupFlow.SnapshotFailed(snapshot.error.message))
                }
            }
        }
    }

    private fun startRestore() {
        val backup = opened ?: return
        val chosen = chosenSections()
        if (chosen.isEmpty()) return
        val rows = runRows(chosen)
        setFlow(BackupFlow.Restoring(rows, cancelling = false))
        job =
            viewModelScope.launch(dispatchers.default) {
                val results = LinkedHashMap<BackupSectionId, SectionResult>()
                try {
                    service.restore(backup, chosen).collect { progress -> apply(progress, results) }
                } catch (e: CancellationException) {
                    finishCancelled(chosen, results)
                    throw e
                }
            }
    }

    private fun chosenSections(): Set<BackupSectionId> {
        val flow = mutableState.value.flow
        val rows =
            when (flow) {
                is BackupFlow.ChoosingRestore -> flow.rows
                is BackupFlow.SnapshotFailed -> lastChoice
                else -> emptyList()
            }
        if (flow is BackupFlow.ChoosingRestore) lastChoice = flow.rows
        return rows.filter { it.selected && it.availability == RestoreAvailability.Available }.map { it.section }.toSet()
    }

    private var lastChoice: List<RestoreRow> = emptyList()

    private fun runRows(chosen: Set<BackupSectionId>): List<RunRow> =
        BackupSections.all
            .filter {
                it.id in chosen
            }.map { RunRow(it.id, it.label, RunPhase.Waiting, 0, 0, null) }

    private fun apply(
        progress: RestoreProgress,
        results: MutableMap<BackupSectionId, SectionResult>,
    ) {
        when (progress) {
            is RestoreProgress.SectionStarted -> {
                updateRun(progress.id) { it.copy(phase = RunPhase.Running, total = progress.total) }
            }

            is RestoreProgress.SectionProgress -> {
                updateRun(progress.id) { it.copy(done = progress.done) }
            }

            is RestoreProgress.SectionFinished -> {
                results[progress.id] = progress.result
                updateRun(progress.id) { it.copy(phase = phaseOf(progress.result), result = progress.result) }
            }

            is RestoreProgress.Finished -> {
                finish(progress.summary)
            }
        }
    }

    private fun phaseOf(result: SectionResult): RunPhase =
        when (result) {
            is SectionResult.Done -> RunPhase.Done
            is SectionResult.Failed -> RunPhase.Failed
            is SectionResult.Skipped -> RunPhase.Skipped
            SectionResult.Cancelled -> RunPhase.Cancelled
        }

    private fun updateRun(
        section: BackupSectionId,
        change: (RunRow) -> RunRow,
    ) {
        mutableState.update {
            val flow = it.flow as? BackupFlow.Restoring ?: return@update it
            it.copy(flow = flow.copy(rows = flow.rows.map { row -> if (row.section == section) change(row) else row }))
        }
    }

    private fun finish(summary: RestoreSummary) {
        val rows = (mutableState.value.flow as? BackupFlow.Restoring)?.rows.orEmpty()
        closeOpened(deleteFile = true)
        setFlow(BackupFlow.Finished(summary, rows))
        viewModelScope.launch(dispatchers.default) { refreshSnapshots() }
    }

    private fun finishCancelled(
        chosen: Set<BackupSectionId>,
        results: Map<BackupSectionId, SectionResult>,
    ) {
        val all = LinkedHashMap<BackupSectionId, SectionResult>()
        for (section in BackupSections.all.map { it.id }.filter { it in chosen }) all[section] = results[section] ?: SectionResult.Cancelled
        val rows =
            (mutableState.value.flow as? BackupFlow.Restoring)?.rows.orEmpty().map { row ->
                if (row.result == null) row.copy(phase = RunPhase.Cancelled, result = SectionResult.Cancelled) else row
            }
        closeOpened(deleteFile = true)
        setFlow(BackupFlow.Finished(RestoreSummary(all, opened?.notes.orEmpty()), rows))
    }

    private fun cancel() {
        when (mutableState.value.flow) {
            is BackupFlow.Restoring -> {
                mutableState.update { state ->
                    (state.flow as? BackupFlow.Restoring)?.let { state.copy(flow = it.copy(cancelling = true)) }
                        ?: state
                }
                job?.cancel()
            }

            is BackupFlow.Exporting, is BackupFlow.Opening -> {
                job?.cancel()
                closeOpened(deleteFile = true)
                setFlow(BackupFlow.Idle)
            }

            BackupFlow.Idle -> {}

            else -> {
                closeOpened(deleteFile = true)
                setFlow(BackupFlow.Idle)
            }
        }
    }

    // Plumbing

    private fun closeOpened(deleteFile: Boolean) {
        opened?.close()
        opened = null
        val file = openedFile
        if (deleteFile && ownsOpenedFile && file != null) discard(file)
        if (deleteFile) {
            openedFile = null
            ownsOpenedFile = false
        }
    }

    private fun discard(path: Path) {
        try {
            fileSystem.delete(path, mustExist = false)
        } catch (ignored: IOException) {
            // A leftover file in the cache is swept at the next start.
        }
    }

    private fun setFlow(flow: BackupFlow) {
        mutableState.update { it.copy(flow = flow) }
    }

    private fun tell(
        text: String,
        isError: Boolean = false,
    ) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), text, isError)) }
    }

    private companion object {
        const val SHARE_DIRECTORY = "backup-share"
        const val SHARE_KEEP_MILLIS = 600_000L
        const val WRONG_PASSWORD_START = "Wrong password"
    }
}
