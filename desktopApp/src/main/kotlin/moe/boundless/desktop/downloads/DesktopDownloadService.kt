package moe.boundless.desktop.downloads

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.desktop.platform.Notifier
import moe.boundless.desktop.ui.downloads.DownloadsText
import moe.boundless.feature.downloads.engine.DownloadEngine
import moe.boundless.feature.downloads.engine.DownloadEngineState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The download service of the desktop app. The engine is the shared coroutine engine of the other platforms: its queue is in the
 * database, so it survives a restart, it keeps the concurrency limits of the Downloads page, and pause and resume are its own. What
 * a desktop has to supply is the loop that starts it and picks up what a closed app left queued, and the notice in the notification
 * area that stands where the Android foreground service stands.
 */
internal class DesktopDownloadService(
    private val engine: DownloadEngine,
    private val store: DownloadStore,
    private val notifier: Notifier,
    private val scope: CoroutineScope,
) {
    /** Starts the engine, picks up the queue the last run left, and begins to watch it for the notification area. */
    fun start() {
        engine.start()
        scope.launch { engine.resumeAfterLaunch() }
        scope.launch {
            DownloadWatcher(
                engine = engine.state,
                queue = store.observeQueue(),
                isCompleted = { chapter -> store.record(chapter)?.isCompleted == true },
                notifier = notifier,
            ).run()
        }
    }

    /** Pauses the queue, for the menu of the notification icon. */
    fun pauseAll() {
        scope.launch { engine.pauseAll() }
    }
}

/**
 * Turns what the engine and the queue say into the notification area: a tooltip with the chapter that is moving, a message when the
 * queue paused itself, and one when the work is over. The icon goes away a few seconds after the last message. Nothing is shown for
 * a queue that was only paused or emptied by the reader.
 */
internal class DownloadWatcher(
    private val engine: Flow<DownloadEngineState>,
    private val queue: Flow<List<DownloadRecord>>,
    private val isCompleted: suspend (ChapterRef) -> Boolean,
    private val notifier: Notifier,
    private val idleGrace: Duration = IDLE_GRACE,
    private val messageTime: Duration = MESSAGE_TIME,
) {
    /** Watches until the caller cancels it. */
    suspend fun run() =
        coroutineScope {
            var idle: Job? = null
            var busy = false
            var finished = 0
            var announcedPause: String? = null
            var previous = emptyMap<String, DownloadRecord>()
            var latest = emptyList<DownloadRecord>()
            combine(engine, queue) { state, rows -> state to rows }.collect { (state, rows) ->
                val now = rows.associateBy { it.key }
                // A chapter that left the queue is either done or was cancelled; the store says which.
                for ((key, record) in previous) if (key !in now && isCompleted(record.chapter)) finished++
                previous = now
                latest = rows
                val notice = state.pauseNotice
                if (notice != null && notice != announcedPause) notifier.notify(DownloadsText.PAUSED_TITLE, notice, warning = true)
                announcedPause = notice
                if (state.active.isNotEmpty()) {
                    idle?.cancel()
                    idle = null
                    busy = true
                    notifier.showProgress(progressText(rows, state.active.size))
                } else if (busy && idle == null) {
                    idle =
                        launch {
                            delay(idleGrace)
                            busy = false
                            val paused = latest.any { it.status == DownloadStatus.Paused }
                            val failed = latest.count { it.status == DownloadStatus.Failed }
                            val done = finished
                            finished = 0
                            if (!paused && (done > 0 || failed > 0)) {
                                notifier.notify(DownloadsText.NOTIFICATION_DONE, summary(done, failed), warning = done == 0)
                                delay(messageTime)
                            }
                            notifier.clear()
                            idle = null
                        }
                }
            }
        }

    private fun progressText(
        rows: List<DownloadRecord>,
        active: Int,
    ): String {
        val head = rows.firstOrNull { it.status == DownloadStatus.Downloading } ?: return DownloadsText.notificationWaiting(active)
        val pages =
            head.pageCount
                ?.takeIf { it > 0 }
                ?.let { " (${head.downloadedPageCount} of $it)" }
                .orEmpty()
        return DownloadsText.NOTIFICATION_TITLE + ": " + DownloadsText.notificationChapter(head.mangaTitle, head.chapterLabel) + pages
    }

    private fun summary(
        done: Int,
        failed: Int,
    ): String =
        when {
            done > 0 && failed > 0 -> DownloadsText.notificationDone(done) + " " + DownloadsText.notificationFailed(failed)
            done > 0 -> DownloadsText.notificationDone(done)
            else -> DownloadsText.notificationFailed(failed)
        }

    private companion object {
        val IDLE_GRACE: Duration = 8.seconds
        val MESSAGE_TIME: Duration = 8.seconds
    }
}
