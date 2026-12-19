package moe.boundless.feature.downloads.screen

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadGate
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadWait

/** One chapter of the Download Queue page. */
public data class QueueRow(
    val key: String,
    val chapter: ChapterRef,
    val title: String,
    val chapterLabel: String,
    val coverUrl: String?,
    val status: DownloadStatus,
    /** How far the transfer is, 0 to 1, or null before the page count is known. */
    val progress: Float?,
    val downloadedPages: Int,
    val pageCount: Int?,
    /** Why the chapter waits, or null. */
    val wait: DownloadWait?,
    /** What went wrong, for a failed chapter. */
    val error: String?,
    /** When the next automatic retry is due for a failed chapter that waits for it, or null. */
    val retryAtEpochMillis: Long? = null,
    /** The automatic retry that waits, or the retries a chapter spent before it gave up. 0 when none was made. */
    val retryAttempt: Int = 0,
    /** How many automatic retries the settings allow. */
    val retryLimit: Int = 0,
    /** The chapter spent every automatic retry and stays failed. */
    val gaveUp: Boolean = false,
)

/** Where the Download Queue page asks the navigation layer to go. */
public sealed interface DownloadQueueDestination {
    /** The series page of a title. */
    public data class Series(
        val series: SeriesRef,
    ) : DownloadQueueDestination
}

/** Everything the Download Queue page shows. */
public data class DownloadQueueUiState(
    val isLoaded: Boolean = false,
    /** The queued, downloading and paused chapters in processing order, then the failed ones. */
    val rows: List<QueueRow> = emptyList(),
    /** Pause All is on. */
    val isPaused: Boolean = false,
    /** Why the queue paused itself, or null. */
    val pauseNotice: String? = null,
    /** The strongest reason queued chapters wait for Wi-Fi. */
    val held: DownloadGate = DownloadGate.Allow,
    val failedCount: Int = 0,
    val message: UserMessage? = null,
    val navRequest: NavRequest<DownloadQueueDestination>? = null,
) {
    /** The rows that are in the queue and can be reordered (the failed ones are after them). */
    val reorderable: List<QueueRow> get() = rows.filter { it.status != DownloadStatus.Failed }
}

/** What the reader can do on the Download Queue page. */
public sealed interface DownloadQueueEvent {
    public data object PauseAll : DownloadQueueEvent

    public data object ResumeAll : DownloadQueueEvent

    /** Stops [key] and removes it with its partial files. */
    public data class Cancel(
        val key: String,
    ) : DownloadQueueEvent

    public data class Retry(
        val key: String,
    ) : DownloadQueueEvent

    public data object RetryAllFailed : DownloadQueueEvent

    /** Removes every failed chapter from the list. */
    public data object ClearFailed : DownloadQueueEvent

    /** The queue in its new order, as record keys. */
    public data class Reorder(
        val orderedKeys: List<String>,
    ) : DownloadQueueEvent

    /** Puts [key] at the front of the queue. */
    public data class MoveToTop(
        val key: String,
    ) : DownloadQueueEvent

    /** Download on Cellular This Session. */
    public data object AllowCellular : DownloadQueueEvent

    public data class OpenSeries(
        val series: SeriesRef,
    ) : DownloadQueueEvent

    public data class MessageShown(
        val id: Long,
    ) : DownloadQueueEvent

    public data class NavHandled(
        val id: Long,
    ) : DownloadQueueEvent
}
