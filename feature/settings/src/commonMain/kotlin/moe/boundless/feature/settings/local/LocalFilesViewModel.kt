package moe.boundless.feature.settings.local

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.local.ImportTarget
import moe.boundless.data.local.ImportedSeries
import moe.boundless.data.local.LOCAL_SOURCE_ID
import moe.boundless.data.local.LocalFiles
import moe.boundless.data.local.LocalImporter
import moe.boundless.data.local.LocalLibrary
import moe.boundless.data.local.LocalMedium
import moe.boundless.data.local.LocalTitles
import moe.boundless.data.local.PickedFile
import moe.boundless.data.local.PickedFolder
import moe.boundless.data.local.folders.WatchedFolders
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * State holder of the Local Files page: the titles the reader imported, the import itself (pick, choose where the files go, run,
 * result) and renaming and deleting a title. The platform copies a picked file where the importer can read it and hands the paths
 * in; the importer deletes the copies when it is done.
 */
public class LocalFilesViewModel internal constructor(
    private val library: LocalLibrary,
    private val importer: LocalImporter,
    private val files: LocalFiles,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val watchedFolders: WatchedFolders? = null,
) : ScreenViewModel<LocalFilesUiState, LocalFilesEvent>() {
    private val mutableState = MutableStateFlow(LocalFilesUiState())
    override val state: StateFlow<LocalFilesUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var picked: List<PickedPath> = emptyList()
    private var pickedFolder: PickedFolder? = null
    private var folderChapters = 0
    private var importJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                library.observeSeries(),
                library.observeChapterCounts(),
            ) { series, counts -> series.map { row(it, counts[it.id] ?: 0) } }.collect { rows ->
                val bytes = library.totalBytes()
                mutableState.update { it.copy(isLoaded = true, titles = rows, totalBytes = bytes) }
            }
        }
    }

    override fun onEvent(event: LocalFilesEvent) {
        when (event) {
            is LocalFilesEvent.FilesPicked -> {
                picks(event.files)
            }

            is LocalFilesEvent.FolderPicked -> {
                folderPicked(PickedFolder(event.name, event.path.toPath(), event.temporary))
            }

            is LocalFilesEvent.ImportAsNew -> {
                run(ImportTarget.NewTitle(event.title))
            }

            is LocalFilesEvent.ImportInto -> {
                run(ImportTarget.ExistingTitle(event.seriesId))
            }

            LocalFilesEvent.DismissChoice -> {
                dropPicks()
            }

            LocalFilesEvent.DismissResult -> {
                mutableState.update { if (it.phase is ImportPhase.Finished) it.copy(phase = ImportPhase.Idle) else it }
            }

            is LocalFilesEvent.Open -> {
                open(event.seriesId)
            }

            is LocalFilesEvent.AskDelete -> {
                mutableState.update { state ->
                    state.copy(
                        deleting =
                            state.titles.firstOrNull {
                                it.id ==
                                    event.seriesId
                            },
                    )
                }
            }

            LocalFilesEvent.DismissDelete -> {
                mutableState.update { it.copy(deleting = null) }
            }

            LocalFilesEvent.ConfirmDelete -> {
                confirmDelete()
            }

            is LocalFilesEvent.AskRename -> {
                mutableState.update { state ->
                    state.copy(
                        renaming =
                            state.titles.firstOrNull {
                                it.id ==
                                    event.seriesId
                            },
                    )
                }
            }

            LocalFilesEvent.DismissRename -> {
                mutableState.update { it.copy(renaming = null) }
            }

            is LocalFilesEvent.Rename -> {
                rename(event.title)
            }

            is LocalFilesEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is LocalFilesEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    override fun onCleared() {
        // A pick nobody chose a place for is a copy in the cache; it goes with the screen.
        discardPicks()
        super.onCleared()
    }

    private fun discardPicks() {
        picked.forEach { runCatching { fileSystem.delete(it.path.toPath(), mustExist = false) } }
        picked = emptyList()
        pickedFolder?.let(::discard)
        pickedFolder = null
    }

    private fun discard(folder: PickedFolder) {
        if (folder.temporary) runCatching { fileSystem.deleteRecursively(folder.path, mustExist = false) }
    }

    private fun folderPicked(folder: PickedFolder) {
        if (mutableState.value.phase is ImportPhase.Running) {
            discard(folder)
            return
        }
        discardPicks()
        pickedFolder = folder
        viewModelScope.launch {
            val preview = importer.previewFolder(folder)
            val names = preview.chapterNames
            folderChapters = names.size
            if (names.isEmpty()) {
                discardPicks()
                mutableState.update {
                    it.copy(
                        phase = ImportPhase.Finished(null, 0, emptyList(), "This folder has no comics or books in it."),
                    )
                }
                return@launch
            }
            val medium = mediumOf(names, preview.pictureBooks)
            val counts = library.chapterCounts()
            val existing =
                if (medium ==
                    null
                ) {
                    emptyList()
                } else {
                    library.allSeries().filter { it.medium == medium }.map { row(it, counts[it.id] ?: 0) }
                }
            mutableState.update {
                it.copy(phase = ImportPhase.Choosing(names, folder.name, existing, isFolder = true, separateBooks = separateBooks(names)))
            }
        }
    }

    private fun picks(list: List<PickedPath>) {
        if (list.isEmpty() || mutableState.value.phase is ImportPhase.Running) {
            list.forEach { runCatching { fileSystem.delete(it.path.toPath(), mustExist = false) } }
            return
        }
        discardPicks()
        picked = list
        viewModelScope.launch {
            val names = list.map { it.name }
            val titles = library.allSeries()
            // A title can take the files when its medium is theirs; a pick of both mediums cannot be added to any.
            val pictureBooks = importer.pictureBooks(list.map { PickedFile(it.name, it.path.toPath()) })
            val medium = mediumOf(names, pictureBooks)
            val counts = library.chapterCounts()
            val existing = if (medium == null) emptyList() else titles.filter { it.medium == medium }.map { row(it, counts[it.id] ?: 0) }
            mutableState.update {
                it.copy(phase = ImportPhase.Choosing(names, LocalTitles.suggest(names), existing, separateBooks = separateBooks(names)))
            }
        }
    }

    private fun dropPicks() {
        discardPicks()
        mutableState.update { if (it.phase is ImportPhase.Choosing) it.copy(phase = ImportPhase.Idle) else it }
    }

    private fun run(target: ImportTarget) {
        val toImport = picked
        val folder = pickedFolder
        if ((toImport.isEmpty() && folder == null) || mutableState.value.phase !is ImportPhase.Choosing) return
        picked = emptyList()
        pickedFolder = null
        mutableState.update { it.copy(phase = ImportPhase.Running(0, if (folder != null) folderChapters else toImport.size)) }
        // The import finishes even when the reader leaves the page.
        importJob =
            viewModelScope.launch {
                val outcome =
                    withContext(NonCancellable) {
                        val progress: (Int, Int) -> Unit = { done, total ->
                            mutableState.update {
                                if (it.phase is ImportPhase.Running) {
                                    it.copy(
                                        phase = ImportPhase.Running(done, total),
                                    )
                                } else {
                                    it
                                }
                            }
                        }
                        if (folder != null) {
                            importer.importFolder(folder, target, progress)
                        } else {
                            importer.import(toImport.map { PickedFile(it.name, it.path.toPath(), temporary = true) }, target, progress)
                        }
                    }
                val phase =
                    when (outcome) {
                        is Outcome.Success -> {
                            val titles = outcome.value.seriesIds
                            ImportPhase.Finished(
                                seriesId = titles.singleOrNull(),
                                imported = outcome.value.imported,
                                skipped = outcome.value.skipped.map { SkippedRow(it.name, it.reason) },
                                failure = null,
                                titles = titles.size,
                            )
                        }

                        is Outcome.Failure -> {
                            ImportPhase.Finished(null, 0, emptyList(), outcome.error.message)
                        }
                    }
                mutableState.update { it.copy(phase = phase) }
            }
    }

    private fun open(seriesId: String) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), SeriesRef(LOCAL_SOURCE_ID, seriesId))) }
    }

    private fun confirmDelete() {
        val row = mutableState.value.deleting ?: return
        mutableState.update { it.copy(deleting = null) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                // A title that came from a watched folder is remembered as deleted, or the next scan would bring it back.
                library.series(row.id)?.sourceFolderId?.let { folderId -> watchedFolders?.ignoreSeries(folderId, row.id) }
                library.removeSeries(row.id)
                files.deleteSeries(row.id)
            }
            mutableState.update { it.copy(message = UserMessage(ids.next(), "Deleted ${row.title}.")) }
        }
    }

    private fun rename(title: String) {
        val row = mutableState.value.renaming ?: return
        val clean = title.trim()
        mutableState.update { it.copy(renaming = null) }
        if (clean.isEmpty() || clean == row.title) return
        viewModelScope.launch {
            val series = library.series(row.id) ?: return@launch
            library.updateDetails(row.id, clean, series.author, series.summary)
        }
    }

    // Two or more e-books each become a title of their own, as the importer does with them, so the sheet asks for no name.
    private fun separateBooks(names: List<String>): Boolean = names.count { LocalTitles.isBookName(it) } >= 2

    // What the picked names say they are: comics, prose, or both. Judged by extension, except that the importer has looked inside the
    // EPUBs and says which are made of pictures (manga), which are comics.
    private fun mediumOf(
        names: List<String>,
        pictureBooks: Set<String>,
    ): LocalMedium? {
        val prose = names.map { name -> name !in pictureBooks && name.lowercase().substringAfterLast('.', "") in PROSE_EXTENSIONS }
        return when {
            prose.all { it } -> LocalMedium.Novel
            prose.none { it } -> LocalMedium.Comics
            else -> null
        }
    }

    private fun row(
        series: ImportedSeries,
        chapters: Int,
    ): LocalTitleRow =
        LocalTitleRow(
            id = series.id,
            title = series.title,
            author = series.author,
            isNovel = series.medium == LocalMedium.Novel,
            chapterCount = chapters,
            coverUrl = series.coverFile?.let { LocalFiles.fileUrl(files.coverFile(series.id, it)) },
        )

    private companion object {
        val PROSE_EXTENSIONS = setOf("epub", "mobi", "azw", "azw3", "prc", "txt", "md")
    }
}
