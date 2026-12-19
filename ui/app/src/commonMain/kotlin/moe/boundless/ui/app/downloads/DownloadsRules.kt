package moe.boundless.ui.app.downloads

import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadWait
import moe.boundless.core.model.downloads.RetryWaitText
import moe.boundless.feature.downloads.screen.QueueRow

/** The line under a queue row, before it is put into words. */
public sealed interface QueueDetail {
    public data object None : QueueDetail

    /** The next automatic retry is [inText] away: attempt [attempt] of [limit]. */
    public data class RetryIn(
        val inText: String,
        val attempt: Int,
        val limit: Int,
    ) : QueueDetail

    /** The next automatic retry is due. */
    public data class RetryDue(
        val attempt: Int,
        val limit: Int,
    ) : QueueDetail

    public data class GaveUp(
        val attempts: Int,
    ) : QueueDetail

    public data class Error(
        val text: String?,
    ) : QueueDetail

    public data object WaitWifi : QueueDetail

    public data object WaitCellular : QueueDetail

    public data class Pages(
        val done: Int,
        val total: Int,
    ) : QueueDetail
}

/** What a queue row says about its status: a failed chapter that waits for its retry reads as waiting. */
public enum class QueueStatusWord {
    Waiting,
    Downloading,
    Paused,
    Failed,
}

/** The rules of the download pages. Pure, so a test pins them. */
public object DownloadsRules {
    /** The order after moving [key] by [delta] places, or null when that is off the list or [key] is not in it. */
    public fun movedBy(
        keys: List<String>,
        key: String,
        delta: Int,
    ): List<String>? {
        val from = keys.indexOf(key)
        val to = from + delta
        if (from < 0 || to < 0 || to >= keys.size) return null
        val next = keys.toMutableList()
        next.add(to, next.removeAt(from))
        return next
    }

    /** The status word of [row]. */
    public fun statusOf(row: QueueRow): QueueStatusWord =
        if (row.wait == DownloadWait.Retry) {
            QueueStatusWord.Waiting
        } else {
            when (row.status) {
                DownloadStatus.Downloading -> QueueStatusWord.Downloading
                DownloadStatus.Paused -> QueueStatusWord.Paused
                DownloadStatus.Failed -> QueueStatusWord.Failed
                else -> QueueStatusWord.Waiting
            }
        }

    /** The detail line of [row] at [nowMillis]. */
    public fun detailOf(
        row: QueueRow,
        nowMillis: Long,
    ): QueueDetail {
        val total = row.pageCount
        return when {
            row.wait == DownloadWait.Retry -> {
                val at = row.retryAtEpochMillis
                val left = if (at == null) 0L else at - nowMillis
                if (at == null || left <= 0L) {
                    QueueDetail.RetryDue(row.retryAttempt, row.retryLimit)
                } else {
                    QueueDetail.RetryIn(RetryWaitText.inText(left), row.retryAttempt, row.retryLimit)
                }
            }

            row.gaveUp -> {
                QueueDetail.GaveUp(row.retryAttempt)
            }

            row.status == DownloadStatus.Failed -> {
                QueueDetail.Error(row.error)
            }

            row.wait == DownloadWait.Wifi -> {
                QueueDetail.WaitWifi
            }

            row.wait == DownloadWait.CellularApproval -> {
                QueueDetail.WaitCellular
            }

            total != null && total > 0 && row.status != DownloadStatus.Queued -> {
                QueueDetail.Pages(row.downloadedPages, total)
            }

            else -> {
                QueueDetail.None
            }
        }
    }

    /** The step a slider snaps to: [raw] rounded to the nearest [step] and held between [min] and [max]. */
    public fun snapped(
        raw: Double,
        min: Int,
        max: Int,
        step: Int,
    ): Int {
        if (step <= 0) return raw.toInt().coerceIn(min, max)
        val steps = kotlin.math.round((raw - min) / step).toInt()
        return (min + steps * step).coerceIn(min, max)
    }
}
