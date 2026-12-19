package moe.boundless.feature.downloads.screen

import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.data.downloads.DownloadedTitle

/** A long action that is running, so the page can show a spinner on its row and refuse a second tap. */
public enum class DownloadsWork {
    Verifying,
    CleaningUp,
    QueueingAll,
    LoadingNovels,
}

/** What the page asks the reader to confirm before doing it. */
public sealed interface DownloadsPending {
    /** Delete Every Download. */
    public data object DeleteAll : DownloadsPending

    /** Download All Missing, with how many titles it will walk. */
    public data class DownloadAllMissing(
        val titles: Int,
    ) : DownloadsPending

    /** Delete the downloads of one title. */
    public data class DeleteTitle(
        val series: SeriesRef,
        val title: String,
        val chapters: Int,
    ) : DownloadsPending
}

/** A library novel the page can export. */
public data class ExportableNovel(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
)

/** Where the Downloads page asks the navigation layer to go. */
public sealed interface DownloadsDestination {
    public data object Queue : DownloadsDestination

    public data class Series(
        val series: SeriesRef,
    ) : DownloadsDestination
}

/** Everything the Downloads page shows. */
public data class DownloadsUiState(
    val isLoaded: Boolean = false,
    val settings: DownloadSettings = DownloadSettings(),
    /** The bytes of every completed chapter. */
    val totalBytes: Long = 0L,
    /** The titles with completed chapters, newest first. */
    val titles: List<DownloadedTitle> = emptyList(),
    /** Chapters queued, downloading or paused. */
    val queueCount: Int = 0,
    val failedCount: Int = 0,
    val isPaused: Boolean = false,
    val working: DownloadsWork? = null,
    val pending: DownloadsPending? = null,
    /** The library novels Export a Novel offers, or null while no picker is open. */
    val novelPicker: List<ExportableNovel>? = null,
    val message: UserMessage? = null,
    val navRequest: NavRequest<DownloadsDestination>? = null,
)

/** What the reader can do on the Downloads page. */
public sealed interface DownloadsEvent {
    public data class SetDownloadAhead(
        val chapters: Int,
    ) : DownloadsEvent

    public data class SetAutoDownloadNewChapters(
        val enabled: Boolean,
    ) : DownloadsEvent

    public data class SetWifiOnlyForAutoDownloads(
        val enabled: Boolean,
    ) : DownloadsEvent

    public data class SetMeteredPolicy(
        val policy: MeteredPolicy,
    ) : DownloadsEvent

    public data class SetAutoDownloadScope(
        val scope: AutoDownloadScope,
    ) : DownloadsEvent

    public data class SetMaxActiveSeries(
        val titles: Int,
    ) : DownloadsEvent

    public data class SetPageThreads(
        val threads: Int,
    ) : DownloadsEvent

    public data class SetRequestDelay(
        val milliseconds: Int,
    ) : DownloadsEvent

    public data class SetRetryCount(
        val retries: Int,
    ) : DownloadsEvent

    public data class SetRetryDelay(
        val milliseconds: Int,
    ) : DownloadsEvent

    public data class SetChapterDelay(
        val seconds: Int,
    ) : DownloadsEvent

    /** Retry Failed Downloads Automatically on or off. */
    public data class SetAutoRetryFailed(
        val enabled: Boolean,
    ) : DownloadsEvent

    /** How many times a failed download is tried again by itself, 1 to 10. */
    public data class SetAutoRetryAttempts(
        val attempts: Int,
    ) : DownloadsEvent

    public data class SetExportFormat(
        val format: ComicExportFormat,
    ) : DownloadsEvent

    public data class SetExportIncludeMetadata(
        val enabled: Boolean,
    ) : DownloadsEvent

    /** Checks that every completed chapter still has its files. */
    public data object Verify : DownloadsEvent

    public data object CleanUp : DownloadsEvent

    /** Asks to confirm Delete Every Download. */
    public data object AskDeleteAll : DownloadsEvent

    /** Asks to confirm Download All Missing. */
    public data object AskDownloadAllMissing : DownloadsEvent

    public data class AskDeleteTitle(
        val series: SeriesRef,
    ) : DownloadsEvent

    /** Opens the list of library novels to export. */
    public data object AskExportNovel : DownloadsEvent

    public data object DismissNovelPicker : DownloadsEvent

    /** The reader confirmed what [DownloadsUiState.pending] asked. */
    public data object ConfirmPending : DownloadsEvent

    public data object DismissPending : DownloadsEvent

    public data object OpenQueue : DownloadsEvent

    public data class OpenSeries(
        val series: SeriesRef,
    ) : DownloadsEvent

    public data class MessageShown(
        val id: Long,
    ) : DownloadsEvent

    public data class NavHandled(
        val id: Long,
    ) : DownloadsEvent
}
