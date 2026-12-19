package moe.boundless.kmp.series.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.kmp.R
import moe.boundless.kmp.series.SeriesTags
import kotlin.math.roundToInt

/** The items of the context menu of a chapter row (design section 5.4). */
internal enum class ChapterMenuAction(
    @StringRes val labelRes: Int,
    val tag: String,
) {
    MarkRead(R.string.series_chapter_mark_read, SeriesTags.ROW_MENU_MARK_READ),
    MarkUnread(R.string.series_chapter_mark_unread, SeriesTags.ROW_MENU_MARK_UNREAD),
    MarkUpTo(R.string.series_chapter_mark_up_to, SeriesTags.ROW_MENU_MARK_UP_TO),
    Star(R.string.series_chapter_star, SeriesTags.ROW_MENU_STAR),
    Unstar(R.string.series_chapter_unstar, SeriesTags.ROW_MENU_UNSTAR),
    Download(R.string.series_chapter_download, SeriesTags.ROW_MENU_DOWNLOAD),
    CancelDownload(R.string.series_chapter_cancel_download, SeriesTags.ROW_MENU_CANCEL_DOWNLOAD),
    DeleteDownload(R.string.series_chapter_delete_download, SeriesTags.ROW_MENU_DELETE_DOWNLOAD),
}

/** One item of a row's menu and whether it can be used. */
@Immutable
internal data class ChapterMenuItem(
    val action: ChapterMenuAction,
    val enabled: Boolean,
)

/**
 * The words of a row's menu as plain strings, read once for the page so that no row looks a string up for the actions it offers a
 * screen reader. [longClick] names what a long press does.
 */
@Immutable
internal class ChapterMenuLabels(
    private val markRead: String,
    private val markUnread: String,
    private val markUpTo: String,
    val longClick: String,
    private val star: String = "",
    private val unstar: String = "",
    private val download: String = "",
    private val cancelDownload: String = "",
    private val deleteDownload: String = "",
) {
    /** The words for [action]. */
    fun of(action: ChapterMenuAction): String =
        when (action) {
            ChapterMenuAction.MarkRead -> markRead
            ChapterMenuAction.MarkUnread -> markUnread
            ChapterMenuAction.MarkUpTo -> markUpTo
            ChapterMenuAction.Star -> star
            ChapterMenuAction.Unstar -> unstar
            ChapterMenuAction.Download -> download
            ChapterMenuAction.CancelDownload -> cancelDownload
            ChapterMenuAction.DeleteDownload -> deleteDownload
        }
}

/** The rules of a chapter row's menu and of the bar under a chapter in progress. */
internal object ChapterRowRules {
    /** The least a bar fills, so a chapter just begun still shows one (the Flutter bar clamps its value from 0.02). */
    const val MIN_BAR_FILL: Float = 0.02f

    /**
     * Whether "Mark read up to here" can be used on [row]. The Flutter menu enables it for a chapter with a number above zero,
     * because the range is made by number. A novel keeps the order the source gave and the holder takes the range in that order
     * ([sourceOrdered]), so a novel chapter needs no number.
     */
    fun canMarkUpTo(
        row: ChapterRow,
        sourceOrdered: Boolean,
    ): Boolean = row.numberText.isNotEmpty() || sourceOrdered

    /**
     * The items of the menu: Mark as read for a chapter not read yet and Mark as unread for one that is, then Mark read up to
     * here, which is enabled by [canMarkUpTo], then Star chapter or Remove star. A title that can be downloaded ([canDownload]) adds
     * the download item that fits the chapter: Download when it has none (or a failed one), Cancel while it is queued or running,
     * Delete once it is saved.
     */
    fun menuFor(
        row: ChapterRow,
        sourceOrdered: Boolean,
        canDownload: Boolean = false,
    ): List<ChapterMenuItem> {
        val items =
            mutableListOf(
                ChapterMenuItem(if (row.isRead) ChapterMenuAction.MarkUnread else ChapterMenuAction.MarkRead, enabled = true),
                ChapterMenuItem(ChapterMenuAction.MarkUpTo, enabled = canMarkUpTo(row, sourceOrdered)),
                ChapterMenuItem(if (row.isStarred) ChapterMenuAction.Unstar else ChapterMenuAction.Star, enabled = true),
            )
        if (canDownload) items += ChapterMenuItem(downloadAction(row), enabled = true)
        return items
    }

    /** The download item that fits the state of [row]'s download. */
    fun downloadAction(row: ChapterRow): ChapterMenuAction =
        when (row.download?.status) {
            null, DownloadStatus.Failed -> ChapterMenuAction.Download
            DownloadStatus.Completed -> ChapterMenuAction.DeleteDownload
            DownloadStatus.Queued, DownloadStatus.Downloading, DownloadStatus.Paused -> ChapterMenuAction.CancelDownload
        }

    /** The event [action] sends for [row]. */
    fun event(
        action: ChapterMenuAction,
        row: ChapterRow,
    ): SeriesEvent =
        when (action) {
            ChapterMenuAction.MarkRead -> SeriesEvent.SetChapterRead(row.id, read = true)
            ChapterMenuAction.MarkUnread -> SeriesEvent.SetChapterRead(row.id, read = false)
            ChapterMenuAction.MarkUpTo -> SeriesEvent.MarkReadUpTo(row.id)
            ChapterMenuAction.Star -> SeriesEvent.SetChapterStarred(row.id, starred = true)
            ChapterMenuAction.Unstar -> SeriesEvent.SetChapterStarred(row.id, starred = false)
            ChapterMenuAction.Download -> SeriesEvent.DownloadChapters(listOf(row.id))
            ChapterMenuAction.CancelDownload, ChapterMenuAction.DeleteDownload -> SeriesEvent.DeleteDownloads(listOf(row.id))
        }

    /**
     * The fill of the thin bar under a chapter, or null when the row shows none: a chapter never opened, or read, has no fraction
     * above zero. A fraction past 1 cannot overfill the bar, and a small one still shows.
     */
    fun barFraction(progress: Double): Float? = if (progress > 0.0) progress.toFloat().coerceIn(MIN_BAR_FILL, 1f) else null

    /** The whole percent a screen reader says for the bar, 1 to 100. Zero for a row with no bar. */
    fun barPercent(progress: Double): Int = if (progress > 0.0) (progress * PERCENT).roundToInt().coerceIn(1, PERCENT) else 0

    private const val PERCENT = 100
}
