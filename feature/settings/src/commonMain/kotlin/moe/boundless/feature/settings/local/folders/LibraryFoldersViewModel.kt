package moe.boundless.feature.settings.local.folders

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.data.local.FolderSummary
import moe.boundless.data.local.LocalLibrary
import moe.boundless.data.local.folders.FolderGrant
import moe.boundless.data.local.folders.FolderKind
import moe.boundless.data.local.folders.FolderScanner
import moe.boundless.data.local.folders.FolderState
import moe.boundless.data.local.folders.ScanPhase
import moe.boundless.data.local.folders.ScanProgress
import moe.boundless.data.local.folders.WatchedFolder
import moe.boundless.data.local.folders.WatchedFolders

/** State holder of the Library Folders section of Local Files: the watched folders, their state, and what can be done about it. */
public class LibraryFoldersViewModel internal constructor(
    private val folders: WatchedFolders,
    private val library: LocalLibrary,
    private val scanner: FolderScanner,
) : ScreenViewModel<LibraryFoldersUiState, LibraryFoldersEvent>() {
    private val mutableState = MutableStateFlow(LibraryFoldersUiState(supported = scanner.supported))
    override val state: StateFlow<LibraryFoldersUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        viewModelScope.launch {
            combine(folders.folders, library.observeFolderSummaries(), scanner.progress) { watched, summaries, progress ->
                watched.map { folder -> row(folder, summaries[folder.id], progress[folder.id]) }
            }.collect { rows -> mutableState.update { it.copy(isLoaded = true, folders = rows) } }
        }
    }

    override fun onEvent(event: LibraryFoldersEvent) {
        when (event) {
            is LibraryFoldersEvent.Add -> {
                add(event.pick)
            }

            is LibraryFoldersEvent.Reconnect -> {
                viewModelScope.launch { scanner.relink(event.folderId, event.pick.toGrant()) }
            }

            is LibraryFoldersEvent.Rescan -> {
                viewModelScope.launch { scanner.scan(event.folderId, manual = true) }
            }

            LibraryFoldersEvent.RescanAll -> {
                viewModelScope.launch { scanner.scanAll(manual = true) }
            }

            is LibraryFoldersEvent.SetAutoScan -> {
                viewModelScope.launch { folders.update(event.folderId) { it.copy(autoScan = event.on) } }
            }

            is LibraryFoldersEvent.Remove -> {
                remove(event)
            }

            is LibraryFoldersEvent.RemoveMissing -> {
                removeMissing(event.folderId)
            }

            is LibraryFoldersEvent.RestoreIgnored -> {
                viewModelScope.launch {
                    folders.update(event.folderId) { it.copy(ignoredSeriesIds = emptyList()) }
                    scanner.scan(event.folderId, manual = true)
                }
            }

            is LibraryFoldersEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun add(pick: FolderPick) {
        viewModelScope.launch {
            val result = scanner.addFolder(pick.toGrant())
            val text =
                if (result.added) {
                    "Added \"${result.folder.name}\". Scanning it now."
                } else {
                    "\"${result.folder.name}\" is already a library folder. Scanning it again."
                }
            mutableState.update { it.copy(message = UserMessage(ids.next(), text)) }
        }
    }

    private fun remove(event: LibraryFoldersEvent.Remove) {
        viewModelScope.launch {
            scanner.removeFolder(event.folderId, event.deleteCopies)
        }
    }

    private fun removeMissing(folderId: String) {
        viewModelScope.launch {
            val removed = scanner.removeMissingChapters(folderId)
            val text = if (removed == 1) "Removed 1 chapter." else "Removed $removed chapters."
            mutableState.update { it.copy(message = UserMessage(ids.next(), text)) }
        }
    }

    private fun row(
        folder: WatchedFolder,
        summary: FolderSummary?,
        progress: ScanProgress?,
    ) = FolderRow(
        id = folder.id,
        name = folder.name,
        displayPath = folder.displayPath,
        identityKey = folder.identityKey,
        health =
            when (folder.state) {
                FolderState.Ok -> FolderHealth.Ok
                FolderState.NeedsReauth -> FolderHealth.NeedsReauth
                FolderState.Missing -> FolderHealth.Missing
                FolderState.Unreadable -> FolderHealth.Unreadable
            },
        lastError = folder.lastError,
        titles = summary?.titles ?: 0,
        chapters = summary?.chapters ?: 0,
        missingChapters = summary?.missing ?: 0,
        lastScanAtEpochMillis = folder.lastScanAtEpochMillis,
        scan = progress?.let { FolderScanUi(it.phase.step(), it.done, it.total, it.name) },
        autoScan = folder.autoScan,
        report =
            folder.lastReport?.let {
                FolderReportUi(
                    it.added,
                    it.updated,
                    it.missing,
                    it.restored,
                    it.failed,
                    it.messages,
                    it.atEpochMillis,
                )
            },
        ignoredTitles = folder.ignoredSeriesIds.size,
    )

    private fun ScanPhase.step() =
        when (this) {
            ScanPhase.Opening -> FolderScanStep.Opening
            ScanPhase.Listing -> FolderScanStep.Listing
            ScanPhase.Importing -> FolderScanStep.Importing
            ScanPhase.Finishing -> FolderScanStep.Finishing
        }

    private fun FolderPick.toGrant() =
        FolderGrant(
            name = name,
            kind =
                when (kind) {
                    FolderPickKind.Tree -> FolderKind.Tree
                    FolderPickKind.Bookmark -> FolderKind.Bookmark
                    FolderPickKind.Path -> FolderKind.Path
                },
            uri = uri,
            bookmark = bookmark,
            identityKey = identityKey,
            displayPath = displayPath,
        )
}
