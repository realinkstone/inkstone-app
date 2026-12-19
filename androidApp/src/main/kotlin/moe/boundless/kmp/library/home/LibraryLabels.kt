package moe.boundless.kmp.library.home

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.kmp.R

/** What a tab of the rail says: a word from the resources for All and Uncategorized, a shelf's own name otherwise. */
@Immutable
internal sealed interface TabLabel {
    /** A built in tab, named from the resources. */
    data class Res(
        @StringRes val res: Int,
    ) : TabLabel

    /** A shelf, named by the reader. */
    data class Named(
        val name: String,
    ) : TabLabel
}

/** The label of this tab. */
internal fun LibraryTab.label(): TabLabel =
    when (kind) {
        LibraryTabKind.All -> TabLabel.Res(R.string.library_tab_all)
        LibraryTabKind.Uncategorized -> TabLabel.Res(R.string.library_tab_uncategorized)
        LibraryTabKind.Shelf -> TabLabel.Named(name.orEmpty())
    }

/** The chip's word for this progress filter. */
@StringRes
internal fun LibraryProgressFilter.labelRes(): Int =
    when (this) {
        LibraryProgressFilter.All -> R.string.library_chip_all
        LibraryProgressFilter.Unread -> R.string.library_chip_unread
        LibraryProgressFilter.Started -> R.string.library_chip_started
        LibraryProgressFilter.Completed -> R.string.library_chip_completed
        LibraryProgressFilter.Downloaded -> R.string.library_chip_downloaded
        LibraryProgressFilter.Tracked -> R.string.library_chip_tracked
    }

/** The sort sheet's word for this sort key. */
@StringRes
internal fun LibrarySortKey.labelRes(): Int =
    when (this) {
        LibrarySortKey.Title -> R.string.library_sort_title
        LibrarySortKey.DateAdded -> R.string.library_sort_date_added
        LibrarySortKey.LastRead -> R.string.library_sort_last_read
        LibrarySortKey.ChapterCount -> R.string.library_sort_chapter_count
        LibrarySortKey.TrackerScore -> R.string.library_sort_tracker_score
        LibrarySortKey.LatestUpdated -> R.string.library_sort_latest_updated
        LibrarySortKey.Random -> R.string.library_sort_random
        LibrarySortKey.UnreadCount -> R.string.library_sort_unread_count
        LibrarySortKey.ReadingProgress -> R.string.library_sort_reading_progress
        LibrarySortKey.NewChapters -> R.string.library_sort_new_chapters
    }

/** A shelf's own sort, in the sort sheet's words. The Library default and Custom Order have words of their own. */
@StringRes
internal fun CategorySortMode.labelRes(): Int =
    when (this) {
        CategorySortMode.LibraryDefault -> R.string.library_categories_sort_default
        CategorySortMode.CustomOrder -> R.string.library_categories_sort_custom
        CategorySortMode.Title -> R.string.library_sort_title
        CategorySortMode.DateAdded -> R.string.library_sort_date_added
        CategorySortMode.LastRead -> R.string.library_sort_last_read
        CategorySortMode.ChapterCount -> R.string.library_sort_chapter_count
        CategorySortMode.TrackerScore -> R.string.library_sort_tracker_score
        CategorySortMode.LatestUpdated -> R.string.library_sort_latest_updated
        CategorySortMode.Random -> R.string.library_sort_random
        CategorySortMode.UnreadCount -> R.string.library_sort_unread_count
        CategorySortMode.ReadingProgress -> R.string.library_sort_reading_progress
        CategorySortMode.NewChapters -> R.string.library_sort_new_chapters
    }

/** The word for a display mode. */
@StringRes
internal fun LibraryDisplayMode.labelRes(): Int =
    when (this) {
        LibraryDisplayMode.Grid -> R.string.library_display_grid
        LibraryDisplayMode.CompactGrid -> R.string.library_display_compact_grid
        LibraryDisplayMode.List -> R.string.library_display_list
        LibraryDisplayMode.DetailedList -> R.string.library_display_detailed_list
    }

/** The word for a grid density. */
@StringRes
internal fun LibraryGridDensity.labelRes(): Int =
    when (this) {
        LibraryGridDensity.Compact -> R.string.library_density_compact
        LibraryGridDensity.Medium -> R.string.library_density_medium
        LibraryGridDensity.Large -> R.string.library_density_large
    }

/** The name of a progress readout in the sort sheet. */
@StringRes
internal fun LibraryProgressReadout.nameRes(): Int =
    when (this) {
        LibraryProgressReadout.None -> R.string.library_readout_name_off
        LibraryProgressReadout.PercentRead -> R.string.library_readout_name_percent_read
        LibraryProgressReadout.PercentLeft -> R.string.library_readout_name_percent_left
        LibraryProgressReadout.ChaptersRead -> R.string.library_readout_name_chapters_read
        LibraryProgressReadout.ChaptersLeft -> R.string.library_readout_name_chapters_left
    }

/** The filter sheet's word for a publication status. */
@StringRes
internal fun MangaStatus.filterLabelRes(): Int =
    when (this) {
        MangaStatus.Ongoing -> R.string.library_status_ongoing
        MangaStatus.Completed -> R.string.library_status_completed
        MangaStatus.Hiatus -> R.string.library_status_hiatus
        MangaStatus.Cancelled -> R.string.library_status_cancelled
        MangaStatus.Unknown -> R.string.library_status_unknown
    }

/** The filter sheet's word for the Type filter. */
@StringRes
internal fun LibraryContentType.labelRes(): Int =
    when (this) {
        LibraryContentType.All -> R.string.library_type_all
        LibraryContentType.Comics -> R.string.library_type_comics
        LibraryContentType.Novels -> R.string.library_type_novels
    }

/** The statuses the filter sheet offers, in the enum's order (the Flutter list shows the ones present; the holder cannot say which). */
internal val StatusChoices: List<MangaStatus> = MangaStatus.entries
