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
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadWait
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.feature.downloads.engine.DownloadEngine

/**
 * State holder of the Download Queue page: the chapters waiting, downloading, paused and failed, with Pause All, retry, cancel,
 * reorder and Download on Cellular This Session. It reads the store and the engine's state and sends every change to the engine.
 * A failed chapter that waits for an automatic retry, or gave up, carries what the row says about it.
 */
public class DownloadQueueViewModel internal constructor(
    private val store: DownloadStore,
    private val engine: DownloadEngine,
    private val preferences: DownloadPreferences,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<DownloadQueueUiState, DownloadQueueEvent>() {
    private val mutableState = MutableStateFlow(DownloadQueueUiState())
    override val state: StateFlow<DownloadQueueUiState> = mutableState.asStateFlow()
    private val ids = IdSequence()

    init {
        viewModelScope.launch(dispatchers.default) {
            combine(
                store.observeQueue(),
                store.observePaused(),
                engine.state,
                preferences.settings,
            ) { records, paused, engineState, settings ->
                val rows = records.map { it.toRow(engineState.waits[it.key], settings) }
                DownloadQueueUiState(
                    isLoaded = true,
                    rows = rows,
                    isPaused = paused,
                    pauseNotice = engineState.pauseNotice,
                    held = engineState.held,
                    failedCount = rows.count { it.status == DownloadStatus.Failed },
                )
            }.collect { next -> mutableState.update { next.copy(message = it.message, navRequest = it.navRequest) } }
        }
    }

    override fun onEvent(event: DownloadQueueEvent) {
        when (event) {
            DownloadQueueEvent.PauseAll -> {
                run { engine.pauseAll() }
            }

            DownloadQueueEvent.ResumeAll -> {
                run { engine.resumeAll() }
            }

            is DownloadQueueEvent.Cancel -> {
                chapterOf(event.key)?.let { chapter -> run { engine.cancel(chapter) } }
            }

            is DownloadQueueEvent.Retry -> {
                chapterOf(event.key)?.let { chapter -> run { engine.retry(chapter) } }
            }

            DownloadQueueEvent.RetryAllFailed -> {
                run {
                    val count = engine.retryAllFailed()
                    tell(
                        if (count ==
                            0
                        ) {
                            "No failed downloads."
                        } else if (count == 1) {
                            "1 chapter queued again."
                        } else {
                            "$count chapters queued again."
                        },
                    )
                }
            }

            DownloadQueueEvent.ClearFailed -> {
                run {
                    for (record in store.failed()) engine.cancel(record.chapter)
                }
            }

            is DownloadQueueEvent.Reorder -> {
                run { engine.reorder(event.orderedKeys) }
            }

            is DownloadQueueEvent.MoveToTop -> {
                run {
                    val keys = store.queue().map { it.key }
                    if (event.key in keys) engine.reorder(listOf(event.key) + keys.filter { it != event.key })
                }
            }

            DownloadQueueEvent.AllowCellular -> {
                engine.allowCellularThisSession()
            }

            is DownloadQueueEvent.OpenSeries -> {
                mutableState.update { it.copy(navRequest = NavRequest(ids.next(), DownloadQueueDestination.Series(event.series))) }
            }

            is DownloadQueueEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is DownloadQueueEvent.NavHandled -> {
                mutableState.update {
                    if (it.navRequest?.id ==
                        event.id
                    ) {
                        it.copy(navRequest = null)
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun chapterOf(key: String) =
        mutableState.value.rows
            .firstOrNull { it.key == key }
            ?.chapter

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch(dispatchers.default) { block() }
    }

    private fun tell(text: String) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), text)) }
    }

    // With the setting off, a chapter that waited reads as a plain failure until the engine drops its retry.
    private fun DownloadRecord.toRow(
        wait: DownloadWait?,
        settings: DownloadSettings,
    ): QueueRow {
        val retrying = settings.autoRetryFailed && isWaitingToRetry
        val gaveUp = settings.autoRetryFailed && hasGivenUp
        return QueueRow(
            key = key,
            chapter = chapter,
            title = mangaTitle,
            chapterLabel = chapterLabel,
            coverUrl = coverUrl,
            status = status,
            progress = progress,
            downloadedPages = downloadedPageCount,
            pageCount = pageCount,
            wait = wait ?: DownloadWait.Retry.takeIf { retrying },
            error = errorMessage,
            retryAtEpochMillis = nextRetryAtEpochMillis.takeIf { retrying },
            retryAttempt = if (retrying || gaveUp) attemptCount else 0,
            retryLimit = settings.autoRetryAttempts,
            gaveUp = gaveUp,
        )
    }
}
