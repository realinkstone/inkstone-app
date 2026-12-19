package moe.boundless.feature.downloads.screen

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryFilters
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.downloads.engine.DownloadTitle

/**
 * State holder of the Downloads page (Settings, Downloads): the download settings, the storage the saved chapters take, the titles
 * with downloads, and the actions that sweep them: Verify Downloads, Clean Up Orphaned Files, Delete Every Download and Download All
 * Missing. A setting that gates the queue wakes the engine, so the change takes effect at once.
 */
public class DownloadsViewModel internal constructor(
    private val store: DownloadStore,
    private val engine: DownloadEngine,
    private val preferences: DownloadPreferences,
    private val library: LibraryRepository,
    private val pages: LibraryPages,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<DownloadsUiState, DownloadsEvent>() {
    private val mutableState = MutableStateFlow(DownloadsUiState())
    override val state: StateFlow<DownloadsUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        viewModelScope.launch(dispatchers.default) {
            combine(
                preferences.settings,
                store.observeTotalBytes(),
                store.observeTitles(),
                store.observeQueue(),
                store.observePaused(),
            ) { settings, bytes, titles, queue, paused ->
                Loaded(
                    settings,
                    bytes,
                    titles,
                    queue.count { it.status != DownloadStatus.Failed },
                    queue.count {
                        it.status ==
                            DownloadStatus.Failed
                    },
                    paused,
                )
            }.collect { loaded ->
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        settings = loaded.settings,
                        totalBytes = loaded.bytes,
                        titles = loaded.titles,
                        queueCount = loaded.queued,
                        failedCount = loaded.failed,
                        isPaused = loaded.paused,
                    )
                }
            }
        }
    }

    override fun onEvent(event: DownloadsEvent) {
        when (event) {
            is DownloadsEvent.SetDownloadAhead -> edit(wake = false) { it.copy(downloadAhead = event.chapters) }

            is DownloadsEvent.SetAutoDownloadNewChapters -> edit(wake = false) { it.copy(autoDownloadNewChapters = event.enabled) }

            is DownloadsEvent.SetWifiOnlyForAutoDownloads -> edit { it.copy(wifiOnlyForAutoDownloads = event.enabled) }

            is DownloadsEvent.SetMeteredPolicy -> edit { it.copy(meteredPolicy = event.policy) }

            is DownloadsEvent.SetAutoDownloadScope -> edit(wake = false) { it.copy(autoDownloadScope = event.scope) }

            is DownloadsEvent.SetMaxActiveSeries -> edit { it.copy(maxActiveSeries = event.titles) }

            is DownloadsEvent.SetPageThreads -> edit(wake = false) { it.copy(pageThreads = event.threads) }

            is DownloadsEvent.SetRequestDelay -> edit(wake = false) { it.copy(requestDelayMs = event.milliseconds) }

            is DownloadsEvent.SetRetryCount -> edit(wake = false) { it.copy(retryCount = event.retries) }

            is DownloadsEvent.SetRetryDelay -> edit(wake = false) { it.copy(retryDelayMs = event.milliseconds) }

            is DownloadsEvent.SetChapterDelay -> edit(wake = false) { it.copy(chapterDelaySeconds = event.seconds) }

            // Turning it off drops the retries that wait, which the engine does when it wakes.
            is DownloadsEvent.SetAutoRetryFailed -> edit { it.copy(autoRetryFailed = event.enabled) }

            is DownloadsEvent.SetAutoRetryAttempts -> edit(wake = false) { it.copy(autoRetryAttempts = event.attempts) }

            is DownloadsEvent.SetExportFormat -> edit(wake = false) { it.copy(exportFormat = event.format) }

            is DownloadsEvent.SetExportIncludeMetadata -> edit(wake = false) { it.copy(exportIncludeMetadata = event.enabled) }

            DownloadsEvent.Verify -> verify()

            DownloadsEvent.CleanUp -> cleanUp()

            DownloadsEvent.AskDeleteAll -> mutableState.update { it.copy(pending = DownloadsPending.DeleteAll) }

            DownloadsEvent.AskDownloadAllMissing -> askDownloadAll()

            DownloadsEvent.AskExportNovel -> askExportNovel()

            DownloadsEvent.DismissNovelPicker -> mutableState.update { it.copy(novelPicker = null) }

            is DownloadsEvent.AskDeleteTitle -> askDeleteTitle(event.series)

            DownloadsEvent.ConfirmPending -> confirm()

            DownloadsEvent.DismissPending -> mutableState.update { it.copy(pending = null) }

            DownloadsEvent.OpenQueue -> navigate(DownloadsDestination.Queue)

            is DownloadsEvent.OpenSeries -> navigate(DownloadsDestination.Series(event.series))

            is DownloadsEvent.MessageShown -> mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }

            is DownloadsEvent.NavHandled -> mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
        }
    }

    private fun edit(
        wake: Boolean = true,
        change: (DownloadSettings) -> DownloadSettings,
    ) {
        viewModelScope.launch(dispatchers.default) {
            preferences.update(change)
            if (wake) engine.wake()
        }
    }

    private fun verify() {
        if (mutableState.value.working != null) return
        work(DownloadsWork.Verifying) {
            val result = engine.verify()
            tell(
                if (result.missing == 0) {
                    "All ${result.verified} downloaded chapters are intact."
                } else {
                    "${result.verified} intact. ${result.missing} lost files and are marked failed."
                },
            )
        }
    }

    private fun cleanUp() {
        if (mutableState.value.working != null) return
        work(DownloadsWork.CleaningUp) {
            val swept = engine.cleanOrphanedFiles()
            tell(
                if (swept.folders ==
                    0
                ) {
                    "No orphaned files found."
                } else {
                    "Freed ${swept.folders} folders, ${formatBytes(swept.bytesFreed)}."
                },
            )
        }
    }

    private fun askDownloadAll() {
        viewModelScope.launch(dispatchers.default) {
            when (val candidates = library.updateCandidates()) {
                is Outcome.Failure -> tell(candidates.error.message, isError = true)
                is Outcome.Success -> mutableState.update { it.copy(pending = DownloadsPending.DownloadAllMissing(candidates.value.size)) }
            }
        }
    }

    // The library's novels, title order, for Export a Novel. A library of thousands is read a page at a time.
    private fun askExportNovel() {
        if (mutableState.value.working != null) return
        work(DownloadsWork.LoadingNovels) {
            val query = LibraryQuery(filters = LibraryFilters(contentType = LibraryContentType.Novels))
            val novels = ArrayList<ExportableNovel>()
            var cursor: LibraryCursor? = null
            do {
                when (val page = pages.page(query, cursor, NOVEL_PAGE)) {
                    is Outcome.Failure -> {
                        tell(page.error.message, isError = true)
                        return@work
                    }

                    is Outcome.Success -> {
                        page.value.rows.mapTo(novels) { ExportableNovel(it.series, it.title, it.coverUrl) }
                        cursor = page.value.next
                    }
                }
            } while (cursor != null)
            if (novels.isEmpty()) tell("No novels in your library yet.") else mutableState.update { it.copy(novelPicker = novels) }
        }
    }

    private fun askDeleteTitle(series: moe.boundless.core.model.SeriesRef) {
        val title = mutableState.value.titles.firstOrNull { it.series == series } ?: return
        mutableState.update { it.copy(pending = DownloadsPending.DeleteTitle(series, title.title, title.chapters)) }
    }

    private fun confirm() {
        val pending = mutableState.value.pending ?: return
        mutableState.update { it.copy(pending = null) }
        when (pending) {
            DownloadsPending.DeleteAll -> {
                viewModelScope.launch(dispatchers.default) {
                    engine.deleteAll()
                    tell("Every download was deleted.")
                }
            }

            is DownloadsPending.DownloadAllMissing -> {
                downloadAll()
            }

            is DownloadsPending.DeleteTitle -> {
                viewModelScope.launch(dispatchers.default) {
                    val chapters = store.all().filter { it.chapter.series == pending.series }.map { it.chapter }
                    engine.delete(chapters)
                    tell("Deleted the downloads of ${pending.title}.")
                }
            }
        }
    }

    private fun downloadAll() {
        if (mutableState.value.working != null) return
        work(DownloadsWork.QueueingAll) {
            val titles =
                when (val candidates = library.updateCandidates()) {
                    is Outcome.Failure -> {
                        tell(candidates.error.message, isError = true)
                        return@work
                    }

                    is Outcome.Success -> {
                        candidates.value
                    }
                }
            val covers =
                when (val rows = pages.rows(titles.map { it.series })) {
                    is Outcome.Success -> rows.value.associate { it.series to it.coverUrl }
                    is Outcome.Failure -> emptyMap()
                }
            val result = engine.downloadAllMissing(titles.map { DownloadTitle(it.series, it.title, covers[it.series]) })
            tell(
                buildString {
                    append(
                        if (result.queuedChapters == 0) {
                            "Nothing missing to download."
                        } else {
                            "Queued ${result.queuedChapters} chapters from ${result.queuedTitles} titles."
                        },
                    )
                    if (result.skippedTitles > 0) append(" ${result.skippedTitles} waiting on a security check.")
                    if (result.failedTitles > 0) append(" ${result.failedTitles} could not be read.")
                },
            )
        }
    }

    private fun work(
        what: DownloadsWork,
        block: suspend () -> Unit,
    ) {
        mutableState.update { it.copy(working = what) }
        viewModelScope.launch(dispatchers.default) {
            try {
                block()
            } finally {
                mutableState.update { it.copy(working = null) }
            }
        }
    }

    private fun navigate(destination: DownloadsDestination) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }

    private fun tell(
        text: String,
        isError: Boolean = false,
    ) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), text, isError)) }
    }

    private class Loaded(
        val settings: DownloadSettings,
        val bytes: Long,
        val titles: List<moe.boundless.data.downloads.DownloadedTitle>,
        val queued: Int,
        val failed: Int,
        val paused: Boolean,
    )
}

/** A size as a reader reads it: 1.4 GB, 320 MB, 12 KB. Decimal units, the way the system's file sizes are. */
internal fun formatBytes(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= UNIT && unit < units.lastIndex) {
        value /= UNIT
        unit++
    }
    var rounded = kotlin.math.round(value * 10.0) / 10.0
    // 999.96 KB rounds to 1000.0: say 1.0 MB.
    if (unit > 0 && rounded >= UNIT && unit < units.lastIndex) {
        rounded = kotlin.math.round(rounded / UNIT * 10.0) / 10.0
        unit++
    }
    val text = if (unit == 0) value.toLong().toString() else rounded.toString()
    return "$text ${units[unit]}"
}

private const val UNIT = 1000.0
private const val NOVEL_PAGE = 200
