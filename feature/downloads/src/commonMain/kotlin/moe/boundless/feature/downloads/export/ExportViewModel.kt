package moe.boundless.feature.downloads.export

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.ExportOrder
import moe.boundless.core.model.export.ExportException
import moe.boundless.core.preferences.DownloadPreferences
import okio.FileSystem

/**
 * State holder of the export sheet: lists the chapters a title can export, takes the reader's format and selection, runs the export
 * and keeps the finished files until the platform has shared them. Closing the sheet stops a running export and deletes what it made.
 */
public class ExportViewModel internal constructor(
    private val target: ExportTarget,
    private val service: ExportService,
    private val preferences: DownloadPreferences,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : ScreenViewModel<ExportUiState, ExportEvent>() {
    private val mutableState = MutableStateFlow(ExportUiState(title = target.title, isNovel = target.isNovel))
    override val state: StateFlow<ExportUiState> = mutableState.asStateFlow()

    private var records: List<DownloadRecord> = emptyList()
    private var chapters: List<SourceChapter> = emptyList()
    private var labels: Map<String, String> = emptyMap()
    private var novelListing: NovelListing? = null
    private var comicListing: DownloadListing? = null
    private var running: Job? = null
    private var result: ExportResult? = null

    init {
        load()
    }

    override fun onEvent(event: ExportEvent) {
        when (event) {
            is ExportEvent.SelectFormat -> {
                mutableState.update { if (it.phase == ExportPhase.Choosing) it.copy(format = event.format) else it }
            }

            is ExportEvent.SelectNovelFormat -> {
                mutableState.update { if (it.phase == ExportPhase.Choosing) it.copy(novelFormat = event.format) else it }
            }

            is ExportEvent.SelectDirection -> {
                mutableState.update { if (it.phase == ExportPhase.Choosing) it.copy(direction = event.direction) else it }
            }

            is ExportEvent.SelectOrder -> {
                mutableState.update {
                    if (it.phase == ExportPhase.Choosing) it.copy(order = event.order, choices = arrange(event.order)) else it
                }
            }

            is ExportEvent.SetFilePerChapter -> {
                mutableState.update { if (it.phase == ExportPhase.Choosing) it.copy(filePerChapter = event.enabled) else it }
            }

            is ExportEvent.Toggle -> {
                mutableState.update { if (it.phase == ExportPhase.Choosing) it.copy(selected = it.selected.toggled(event.id)) else it }
            }

            ExportEvent.ToggleAll -> {
                mutableState.update {
                    if (it.phase != ExportPhase.Choosing) {
                        it
                    } else {
                        it.copy(
                            selected =
                                if (it.selected.size ==
                                    it.choices.size
                                ) {
                                    emptySet()
                                } else {
                                    it.choices.mapTo(LinkedHashSet()) { c -> c.id }
                                },
                        )
                    }
                }
            }

            ExportEvent.Start -> {
                start()
            }

            ExportEvent.Cancel -> {
                cancel()
            }

            ExportEvent.Retry -> {
                retry()
            }

            ExportEvent.Release -> {
                release()
            }
        }
    }

    private fun load() {
        mutableState.update { it.copy(phase = ExportPhase.Loading, error = null, loadFailed = false) }
        viewModelScope.launch(dispatchers.default) {
            try {
                if (target.isNovel) {
                    novelListing = service.novelChapters(target.series)
                    labels = novelListing?.labels.orEmpty()
                } else {
                    comicListing = service.downloadedChapters(target.series)
                }
                val stored = preferences.settings.first()
                val choices = arrange(stored.exportOrder)
                mutableState.update {
                    it.copy(
                        phase = ExportPhase.Choosing,
                        format = stored.exportFormat,
                        novelFormat = stored.novelExportFormat,
                        direction = stored.exportDirection,
                        order = stored.exportOrder,
                        orderUnavailable = comicListing?.sourceMissing == true,
                        choices = choices,
                        selected = choices.mapTo(LinkedHashSet()) { c -> c.id },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                errorLog.record("The chapters to export could not be read: ${e.message}", LogLevel.Warning)
                mutableState.update {
                    it.copy(
                        phase = ExportPhase.Failed,
                        error = "Could not load chapters. ${messageOf(e)}",
                        loadFailed = true,
                    )
                }
            }
        }
    }

    private fun start() {
        val current = mutableState.value
        if (!current.canStart || running?.isActive == true) return
        mutableState.update { it.copy(phase = ExportPhase.Running, progress = null, error = null, notices = emptyList()) }
        running =
            viewModelScope.launch(dispatchers.default) {
                try {
                    // The sheet opens on the format used last.
                    preferences.update {
                        val chosen = it.copy(exportDirection = current.direction, exportOrder = current.order)
                        if (target.isNovel) {
                            chosen.copy(
                                novelExportFormat = current.novelFormat,
                            )
                        } else {
                            chosen.copy(exportFormat = current.format)
                        }
                    }
                    val made =
                        if (target.isNovel) {
                            service.exportNovel(
                                target,
                                chapters.filter { it.id in current.selected },
                                labels,
                                current.novelFormat,
                                current.direction,
                                current.filePerChapter && current.perChapterApplies,
                            ) { p ->
                                mutableState.update { s ->
                                    s.copy(progress = p)
                                }
                            }
                        } else {
                            val metadata = preferences.settings.first().exportIncludeMetadata
                            service.exportComics(
                                target,
                                records.filter { it.chapter.chapterId in current.selected },
                                current.format,
                                metadata,
                                current.direction,
                                current.filePerChapter && current.perChapterApplies,
                            ) { p ->
                                mutableState.update { s -> s.copy(progress = p) }
                            }
                        }
                    result = made
                    val files = made.files.map { ExportedFile(it.name, it.toString(), fileSystem.metadataOrNull(it)?.size ?: 0L) }
                    mutableState.update { it.copy(phase = ExportPhase.Done, files = files, progress = null, notices = made.notices) }
                } catch (e: CancellationException) {
                    mutableState.update {
                        if (it.phase ==
                            ExportPhase.Running
                        ) {
                            it.copy(phase = ExportPhase.Choosing, progress = null)
                        } else {
                            it
                        }
                    }
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    if (e !is ExportException) errorLog.record("An export failed: ${e.message}", LogLevel.Error)
                    mutableState.update { it.copy(phase = ExportPhase.Failed, error = messageOf(e), progress = null) }
                }
            }
    }

    // Puts the chapters in [order] and returns the rows of the sheet; the lists the export reads follow the same order.
    private fun arrange(order: ExportOrder): List<ExportChoice> {
        novelListing?.let { listing ->
            chapters = listing.ordered(order)
            return chapters.map { c -> ExportChoice(c.id, labels.getValue(c.id), null) }
        }
        records = comicListing?.ordered(order).orEmpty()
        return records.map { ExportChoice(it.chapter.chapterId, it.chapterLabel, it.pageCount) }
    }

    private fun cancel() {
        val job = running ?: return
        job.cancel()
    }

    private fun retry() {
        if (mutableState.value.loadFailed) load() else mutableState.update { it.copy(phase = ExportPhase.Choosing, error = null) }
    }

    private fun release() {
        running?.cancel()
        val made = result ?: return
        result = null
        mutableState.update { it.copy(files = emptyList()) }
        viewModelScope.launch { withContext(NonCancellable) { service.discard(made.workDir) } }
    }

    protected override fun onCleared() {
        running?.cancel()
        val made = result
        result = null
        if (made != null) {
            // The scope is gone, so the folder is deleted here, before the holder is.
            try {
                fileSystem.deleteRecursively(made.workDir, mustExist = false)
            } catch (_: okio.IOException) {
                // The system clears its temporary folder.
            }
        }
        super.onCleared()
    }

    private fun messageOf(error: Throwable): String =
        if (error is ExportException) {
            error.message.orEmpty()
        } else {
            (
                error.message
                    ?: "The export failed."
            )
        }

    private fun Set<String>.toggled(id: String): Set<String> = if (id in this) this - id else this + id
}
