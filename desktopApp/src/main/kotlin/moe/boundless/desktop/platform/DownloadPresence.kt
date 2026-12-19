package moe.boundless.desktop.platform

import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import java.awt.Taskbar
import java.awt.Window

/** Whether chapters download now and how far they are, for the tray icon and the progress on the taskbar button. */
internal data class DownloadPresence(
    /** A chapter is transferring. */
    val active: Boolean = false,
    /** Chapters still to come count too: queued, between chapters, held or waiting to retry. The app stays alive for them. */
    val pending: Boolean = active,
    /** Chapters transferring or waiting their turn. */
    val chapters: Int = 0,
    /** 0 to 1 over the chapters that know their page count, or null while none does. */
    val fraction: Float? = null,
) {
    companion object {
        private val PENDING = setOf(DownloadStatus.Downloading, DownloadStatus.Queued)

        fun of(records: List<DownloadRecord>): DownloadPresence {
            val running = records.filter { it.status == DownloadStatus.Downloading }
            val pages = running.sumOf { it.pageCount ?: 0 }
            return DownloadPresence(
                active = running.isNotEmpty(),
                pending = records.any { it.status in PENDING || it.isWaitingToRetry },
                chapters = records.count { it.status == DownloadStatus.Downloading || it.status == DownloadStatus.Queued },
                fraction = if (pages > 0) running.sumOf { it.downloadedPageCount }.toFloat() / pages else null,
            )
        }
    }
}

/** The progress bar on the taskbar button of the window (Windows 7 and later). Other hosts, and a window the shell hides, do nothing. */
internal object TaskbarProgress {
    private const val PERCENT = 100

    /** The taskbar state and the percent for [presence]: none, a running bar when the fraction is unknown, or the fraction. */
    fun stateOf(presence: DownloadPresence): Pair<Taskbar.State, Int> =
        when {
            !presence.active -> Taskbar.State.OFF to 0
            presence.fraction == null -> Taskbar.State.INDETERMINATE to 0
            else -> Taskbar.State.NORMAL to (presence.fraction * PERCENT).toInt().coerceIn(0, PERCENT)
        }

    /** Shows [presence] on the taskbar button of [window]. */
    fun show(
        window: Window,
        presence: DownloadPresence,
    ) {
        if (!Taskbar.isTaskbarSupported()) return
        val taskbar = Taskbar.getTaskbar()
        if (!taskbar.isSupported(Taskbar.Feature.PROGRESS_STATE_WINDOW)) return
        val (state, percent) = stateOf(presence)
        runCatching {
            taskbar.setWindowProgressState(window, state)
            if (state == Taskbar.State.NORMAL && taskbar.isSupported(Taskbar.Feature.PROGRESS_VALUE_WINDOW)) {
                taskbar.setWindowProgressValue(window, percent)
            }
        }
    }
}
