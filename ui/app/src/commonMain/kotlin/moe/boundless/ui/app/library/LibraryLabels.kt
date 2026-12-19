package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_chip_all
import moe.boundless.ui.app.resources.library_chip_completed
import moe.boundless.ui.app.resources.library_chip_downloaded
import moe.boundless.ui.app.resources.library_chip_started
import moe.boundless.ui.app.resources.library_chip_tracked
import moe.boundless.ui.app.resources.library_chip_unread
import moe.boundless.ui.app.resources.library_density_compact
import moe.boundless.ui.app.resources.library_density_large
import moe.boundless.ui.app.resources.library_density_medium
import moe.boundless.ui.app.resources.library_display_compact_grid
import moe.boundless.ui.app.resources.library_display_detailed_list
import moe.boundless.ui.app.resources.library_display_grid
import moe.boundless.ui.app.resources.library_display_list
import moe.boundless.ui.app.resources.library_readout_name_chapters_left
import moe.boundless.ui.app.resources.library_readout_name_chapters_read
import moe.boundless.ui.app.resources.library_readout_name_off
import moe.boundless.ui.app.resources.library_readout_name_percent_left
import moe.boundless.ui.app.resources.library_readout_name_percent_read
import moe.boundless.ui.app.resources.library_sort_chapter_count
import moe.boundless.ui.app.resources.library_sort_date_added
import moe.boundless.ui.app.resources.library_sort_last_read
import moe.boundless.ui.app.resources.library_sort_latest_updated
import moe.boundless.ui.app.resources.library_sort_new_chapters
import moe.boundless.ui.app.resources.library_sort_random
import moe.boundless.ui.app.resources.library_sort_reading_progress
import moe.boundless.ui.app.resources.library_sort_title
import moe.boundless.ui.app.resources.library_sort_tracker_score
import moe.boundless.ui.app.resources.library_sort_unread_count
import moe.boundless.ui.app.resources.library_status_cancelled
import moe.boundless.ui.app.resources.library_status_completed
import moe.boundless.ui.app.resources.library_status_hiatus
import moe.boundless.ui.app.resources.library_status_ongoing
import moe.boundless.ui.app.resources.library_status_unknown
import moe.boundless.ui.app.resources.library_tab_all
import moe.boundless.ui.app.resources.library_tab_uncategorized
import moe.boundless.ui.app.resources.library_type_all
import moe.boundless.ui.app.resources.library_type_comics
import moe.boundless.ui.app.resources.library_type_novels
import org.jetbrains.compose.resources.StringResource

/** What a tab of the rail says: a word from the resources for All and Uncategorized, a shelf's own name otherwise. */
@Immutable
internal sealed interface TabLabel {
    /** A built in tab, named from the resources. */
    data class Builtin(
        val res: StringResource,
    ) : TabLabel

    /** A shelf, named by the reader. */
    data class Named(
        val name: String,
    ) : TabLabel
}

/** The label of this tab. */
internal fun LibraryTab.label(): TabLabel =
    when (kind) {
        LibraryTabKind.All -> TabLabel.Builtin(Res.string.library_tab_all)
        LibraryTabKind.Uncategorized -> TabLabel.Builtin(Res.string.library_tab_uncategorized)
        LibraryTabKind.Shelf -> TabLabel.Named(name.orEmpty())
    }

/** The chip's word for this progress filter. */
internal fun LibraryProgressFilter.labelRes(): StringResource =
    when (this) {
        LibraryProgressFilter.All -> Res.string.library_chip_all
        LibraryProgressFilter.Unread -> Res.string.library_chip_unread
        LibraryProgressFilter.Started -> Res.string.library_chip_started
        LibraryProgressFilter.Completed -> Res.string.library_chip_completed
        LibraryProgressFilter.Downloaded -> Res.string.library_chip_downloaded
        LibraryProgressFilter.Tracked -> Res.string.library_chip_tracked
    }

/** The sort sheet's word for this sort key. */
internal fun LibrarySortKey.labelRes(): StringResource =
    when (this) {
        LibrarySortKey.Title -> Res.string.library_sort_title
        LibrarySortKey.DateAdded -> Res.string.library_sort_date_added
        LibrarySortKey.LastRead -> Res.string.library_sort_last_read
        LibrarySortKey.ChapterCount -> Res.string.library_sort_chapter_count
        LibrarySortKey.TrackerScore -> Res.string.library_sort_tracker_score
        LibrarySortKey.LatestUpdated -> Res.string.library_sort_latest_updated
        LibrarySortKey.Random -> Res.string.library_sort_random
        LibrarySortKey.UnreadCount -> Res.string.library_sort_unread_count
        LibrarySortKey.ReadingProgress -> Res.string.library_sort_reading_progress
        LibrarySortKey.NewChapters -> Res.string.library_sort_new_chapters
    }

/** The word for a display mode. */
internal fun LibraryDisplayMode.labelRes(): StringResource =
    when (this) {
        LibraryDisplayMode.Grid -> Res.string.library_display_grid
        LibraryDisplayMode.CompactGrid -> Res.string.library_display_compact_grid
        LibraryDisplayMode.List -> Res.string.library_display_list
        LibraryDisplayMode.DetailedList -> Res.string.library_display_detailed_list
    }

/** The word for a grid density. */
internal fun LibraryGridDensity.labelRes(): StringResource =
    when (this) {
        LibraryGridDensity.Compact -> Res.string.library_density_compact
        LibraryGridDensity.Medium -> Res.string.library_density_medium
        LibraryGridDensity.Large -> Res.string.library_density_large
    }

/** The name of a progress readout in the sort sheet. */
internal fun LibraryProgressReadout.nameRes(): StringResource =
    when (this) {
        LibraryProgressReadout.None -> Res.string.library_readout_name_off
        LibraryProgressReadout.PercentRead -> Res.string.library_readout_name_percent_read
        LibraryProgressReadout.PercentLeft -> Res.string.library_readout_name_percent_left
        LibraryProgressReadout.ChaptersRead -> Res.string.library_readout_name_chapters_read
        LibraryProgressReadout.ChaptersLeft -> Res.string.library_readout_name_chapters_left
    }

/** The filter sheet's word for a publication status. */
internal fun MangaStatus.filterLabelRes(): StringResource =
    when (this) {
        MangaStatus.Ongoing -> Res.string.library_status_ongoing
        MangaStatus.Completed -> Res.string.library_status_completed
        MangaStatus.Hiatus -> Res.string.library_status_hiatus
        MangaStatus.Cancelled -> Res.string.library_status_cancelled
        MangaStatus.Unknown -> Res.string.library_status_unknown
    }

/** The filter sheet's word for the Type filter. */
internal fun LibraryContentType.labelRes(): StringResource =
    when (this) {
        LibraryContentType.All -> Res.string.library_type_all
        LibraryContentType.Comics -> Res.string.library_type_comics
        LibraryContentType.Novels -> Res.string.library_type_novels
    }

/** The statuses the filter sheet offers, in the enum's order. */
internal val StatusChoices: List<MangaStatus> = MangaStatus.entries
