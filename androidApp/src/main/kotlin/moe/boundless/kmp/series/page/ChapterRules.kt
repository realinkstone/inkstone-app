package moe.boundless.kmp.series.page

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.series.ChapterFilters
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.VolumesState
import moe.boundless.kmp.R
import moe.boundless.kmp.series.SeriesTags

/** The content type of every chapter row, so the list reuses their composition work. */
internal const val CHAPTER_CONTENT_TYPE = "chapter"

/** The content type of the one item that stands in for the chapter rows while they are loading, failed or empty. */
internal const val CHAPTER_STATE_CONTENT_TYPE = "chapter_state"

/**
 * Keys of the fixed items of the lists. They are Ints, which never equal a chapter id (a string from the source), so a fixed item
 * never clashes with a row, whatever ids a source sends (a lazy list throws on a repeated key).
 */
internal const val KEY_HEADER: Int = -1
internal const val KEY_RESUME: Int = -2

/** The About card of the databases, after the resume button. */
internal const val KEY_ABOUT: Int = -3
internal const val KEY_CHAPTERS_HEADER: Int = -3
internal const val KEY_CHAPTER_STATE: Int = -4

/** The tracking card, after the resume button. */
internal const val KEY_TRACKING: Int = -5

/** The friends reading the title, between the tracking card and the About card. Empty, so no height, for a reader with none. */
internal const val KEY_FRIENDS: Int = -6

/** The Also Available From row, after the Continue button. */
internal const val KEY_COPIES: Int = -7

/** The content types of the fixed items. */
internal const val TYPE_HEADER = "header"
internal const val TYPE_RESUME = "resume"

internal const val TYPE_ABOUT = "about"
internal const val TYPE_TRACKING = "tracking"
internal const val TYPE_FRIENDS = "friends"
internal const val TYPE_COPIES = "copies"
internal const val TYPE_CHAPTERS_HEADER = "chapters_header"

/** The number of details items of the page: the header block, and the Continue button when there is one. */
internal fun infoItemCount(resume: ResumeAction?): Int = if (resume == null) 1 else 2

/** What the Chapters header says about the list: how many chapters pass the filters out of how many the source listed. */
internal sealed interface ChapterCountText {
    /** The source listed nothing yet, so there is no number to show. */
    data object None : ChapterCountText

    /** Every chapter is shown. */
    data class All(
        val total: Int,
    ) : ChapterCountText

    /** The filters hide some: [shown] of [total]. */
    data class Filtered(
        val shown: Int,
        val total: Int,
    ) : ChapterCountText
}

/** The count for a list with [shown] rows out of [total] chapters. */
internal fun chapterCountText(
    shown: Int,
    total: Int,
): ChapterCountText =
    when {
        total <= 0 -> ChapterCountText.None
        shown == total -> ChapterCountText.All(total)
        else -> ChapterCountText.Filtered(shown, total)
    }

/** What the Chapters header shows and which of its buttons exist. */
@Immutable
internal data class ChaptersHeaderModel(
    val count: ChapterCountText,
    /** False for a novel, whose chapters keep the order the source gave. */
    val canSort: Boolean,
    val newestFirst: Boolean,
    /** A filter other than the order is on, so the filter button says so. */
    val narrowing: Boolean,
    /** A source that sends release dates after the list is still sending them. */
    val fillingDates: Boolean,
    /** A refresh or a reload runs over rows that are on screen. */
    val loadingRows: Boolean,
    /** The title can be downloaded, so the header offers the download menu. */
    val canDownload: Boolean = false,
    /** Some chapter of the title has a download, so the menu offers to delete them. */
    val hasDownloads: Boolean = false,
    /** The title has a volumes edition: the switch shows, and while [VolumesHeader.showing] the header counts volumes. */
    val volumes: VolumesHeader? = null,
    /** The wide layout offers the grid of cells beside the rows. */
    val offersGrid: Boolean = false,
    /** The reader chose the grid. */
    val grid: Boolean = false,
    /** "About 3h left", the estimate for the unread chapters; null while it has nothing to say or is switched off. */
    val timeLeft: String? = null,
)

/** The Chapters and Volumes switch of the header. */
@Immutable
internal data class VolumesHeader(
    val showing: Boolean,
    /** How many volumes the list holds, 0 until they are loaded. */
    val total: Int,
)

/** What the download menu of the header offers. */
internal enum class DownloadChoice(
    @StringRes val labelRes: Int,
    val tag: String,
) {
    Next5(R.string.series_download_next_5, SeriesTags.DOWNLOAD_NEXT_5),
    Next10(R.string.series_download_next_10, SeriesTags.DOWNLOAD_NEXT_10),
    Unread(R.string.series_download_unread, SeriesTags.DOWNLOAD_UNREAD),
    All(R.string.series_download_all, SeriesTags.DOWNLOAD_ALL),
    DeleteAll(R.string.series_download_delete_all, SeriesTags.DOWNLOAD_DELETE_ALL),
    ;

    /** The event this choice sends. */
    fun event(): SeriesEvent =
        when (this) {
            Next5 -> SeriesEvent.DownloadNext(NEXT_FEW)
            Next10 -> SeriesEvent.DownloadNext(NEXT_MANY)
            Unread -> SeriesEvent.DownloadUnread
            All -> SeriesEvent.DownloadAll
            DeleteAll -> SeriesEvent.DeleteAllDownloads
        }

    private companion object {
        const val NEXT_FEW = 5
        const val NEXT_MANY = 10
    }
}

/** The header model for a list in [chapters] under [filters]. */
internal fun chaptersHeaderModel(
    chapters: ChapterListState,
    filters: ChapterFilters,
    canDownload: Boolean = false,
    downloadedCount: Int = 0,
    volumes: VolumesState? = null,
    offersGrid: Boolean = false,
    timeLeft: String? = null,
): ChaptersHeaderModel =
    ChaptersHeaderModel(
        count = chapterCountText(shown = chapters.rows.size, total = chapters.total),
        canSort = chapters.canSort,
        newestFirst = filters.sort == ChapterSort.NewestFirst,
        narrowing = filters.isNarrowing,
        fillingDates = chapters.isFillingDates,
        loadingRows = chapters.isLoading && chapters.rows.isNotEmpty(),
        canDownload = canDownload,
        hasDownloads = canDownload && (downloadedCount > 0 || chapters.rows.any { it.download != null }),
        volumes = volumes?.let { VolumesHeader(showing = it.isShowing, total = it.total) },
        offersGrid = offersGrid,
        grid = filters.grid,
        timeLeft = timeLeft,
    )

/** Which parts the filter sheet has: a switch or a row of chips that could do nothing is not shown. */
@Immutable
internal data class FilterSections(
    val groups: Boolean,
    val merge: Boolean,
    val sort: Boolean,
)

/** Group chips only for two or more groups, merge only when it would remove something, sort only when the order can change. */
internal fun filterSections(chapters: ChapterListState): FilterSections =
    FilterSections(
        groups = chapters.scanlators.size >= 2,
        merge = chapters.hasDuplicates,
        sort = chapters.canSort,
    )

/** The other order: what the sort button switches to. */
internal fun ChapterSort.flipped(): ChapterSort = if (this == ChapterSort.NewestFirst) ChapterSort.OldestFirst else ChapterSort.NewestFirst

/** The label of the Continue button: Continue once the reader has started, Start reading before. The chapter's name follows it. */
@StringRes
internal fun ResumeAction.labelRes(): Int = if (isContinue) R.string.series_continue_with else R.string.series_start_with

/** The kind of a title, as the header names it. */
@StringRes
internal fun SourceMedium.seriesLabelRes(): Int =
    when (this) {
        SourceMedium.Comics -> R.string.series_medium_comics
        SourceMedium.Novel -> R.string.series_medium_novel
        SourceMedium.Both -> R.string.series_medium_both
        SourceMedium.Video -> R.string.series_medium_video
    }

/** Joins the parts of a line that are there, with a middle dot. Null for none, so the caller draws nothing. */
internal fun metaLine(vararg parts: String?): String? =
    parts
        .filter { !it.isNullOrBlank() }
        .joinToString(" · ")
        .ifEmpty { null }

/**
 * The events the page's controls send, as ready made lambdas. One instance serves the whole page (it is remembered on the
 * event callback), so a list item takes a stable lambda and allocates none of its own.
 */
@Stable
internal class SeriesActions(
    private val send: (SeriesEvent) -> Unit,
) {
    val retry: () -> Unit = { send(SeriesEvent.Retry) }
    val refresh: () -> Unit = { send(SeriesEvent.Refresh) }
    val toggleSynopsis: () -> Unit = { send(SeriesEvent.ToggleSynopsis) }
    val paneShown: (Int) -> Unit = { pane -> send(SeriesEvent.PaneShown(pane)) }
    val revealCover: () -> Unit = { send(SeriesEvent.RevealCover) }
    val resume: () -> Unit = { send(SeriesEvent.Resume) }
    val clearFilters: () -> Unit = { send(SeriesEvent.ClearChapterFilters) }
    val openChapter: (String) -> Unit = { id -> send(SeriesEvent.OpenChapter(id)) }
    val setSort: (ChapterSort) -> Unit = { sort -> send(SeriesEvent.SetSort(sort)) }
    val search: (String) -> Unit = { text -> send(SeriesEvent.SearchChapters(text)) }
    val selectGroup: (String?) -> Unit = { group -> send(SeriesEvent.SelectScanlator(group)) }
    val setHideRead: (Boolean) -> Unit = { enabled -> send(SeriesEvent.SetHideRead(enabled)) }
    val setMergeDuplicates: (Boolean) -> Unit = { enabled -> send(SeriesEvent.SetMergeDuplicates(enabled)) }
    val setChapterGrid: (Boolean) -> Unit = { enabled -> send(SeriesEvent.SetChapterGrid(enabled)) }
    val toggleLibrary: () -> Unit = { send(SeriesEvent.ToggleLibrary) }
    val markAllRead: () -> Unit = { send(SeriesEvent.MarkAllRead) }
    val markAllUnread: () -> Unit = { send(SeriesEvent.MarkAllUnread) }
    val chooseChapter: (String) -> Unit = { id -> send(SeriesEvent.ChooseChapter(id)) }
    val dismissChapterChoices: () -> Unit = { send(SeriesEvent.DismissChapterChoices) }
    val setShowVolumes: (Boolean) -> Unit = { show -> send(SeriesEvent.SetShowVolumes(show)) }
    val retryVolumes: () -> Unit = { send(SeriesEvent.RetryVolumes) }
    val openVolume: (String) -> Unit = { id -> send(SeriesEvent.OpenVolume(id)) }

    /** A pick of a chapter row's context menu, as the event it stands for. */
    val chapterMenu: (ChapterMenuAction, ChapterRow) -> Unit = { action, row -> send(ChapterRowRules.event(action, row)) }

    /** A pick of the download menu of the Chapters header. */
    val download: (DownloadChoice) -> Unit = { choice -> send(choice.event()) }
}
