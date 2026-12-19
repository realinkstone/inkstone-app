package moe.boundless.desktop.ui.history

import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.desktop.ui.common.Tr
import moe.boundless.feature.history.RecencyBucket

private const val FIRST_MONTH = 1
private const val LAST_MONTH = 12

/** The words of the History tab. The sentences that depend on a number or on a choice are functions. */
internal object HistoryText {
    const val TITLE = "History"
    const val CANCEL = "Cancel"
    const val LOADING = "Loading history"

    const val SEARCH_HINT = "Search your history"
    const val DISPLAY = "Sort and filter"
    const val DISPLAY_ACTIVE = "Sort and filter, some filters are on"
    const val CLEAR_OPEN = "Clear history"
    const val CLEAR_DIALOG_TITLE = "Clear history?"
    const val CLEAR_CONFIRM = "Clear"

    val EMPTY_NONE: String get() = Tr.t("Nothing read yet.")
    val EMPTY_NONE_BODY: String get() = Tr.t("Chapters you read show up here.")
    val EMPTY_MATCH: String get() = Tr.t("No matches.")
    val EMPTY_MATCH_FILTERS: String get() = Tr.t("Nothing in your history matches these filters.")
    val EMPTY_MATCH_SEARCH: String get() = Tr.t("Nothing in your history matches that search.")
    const val EMPTY_CLEAR = "Clear filters"
    const val FAILED_TITLE = "History did not load"
    const val FAILED_BODY = "Something went wrong reading your history."
    const val RETRY = "Try again"

    val ROW_OPEN: String get() = Tr.t("Open this chapter")
    val ROW_REVEAL: String get() = Tr.t("Show the cover")
    const val ROW_IN_LIBRARY = "In your library"
    const val ROW_REMOVE = "Remove from history"
    const val COVER_HIDDEN = "Cover hidden by your content settings"

    val MENU_OPEN: String get() = Tr.t("Open")
    val MENU_RESUME: String get() = Tr.t("Resume")
    val MENU_OPEN_SERIES: String get() = Tr.t("Open title page")
    val MENU_REMOVE_CHAPTER: String get() = Tr.t("Remove this chapter")
    val MENU_REMOVE_TITLE: String get() = Tr.t("Remove title")
    val MENU_COPY: String get() = Tr.t("Copy title")
    const val COPIED = "Copied the title."

    const val UNDO = "Undo"
    const val UNDO_DISMISS = "Dismiss"

    val SHEET_TITLE: String get() = Tr.t("Sort and filter")
    val SHEET_RESET: String get() = Tr.t("Reset")
    val SHEET_DONE: String get() = Tr.t("Done")
    val SHEET_SORT_BY: String get() = Tr.t("Sort by")
    val SHEET_CHOSEN: String get() = Tr.t("In use")
    val SHEET_GROUP_BY_DATE: String get() = Tr.t("Group by date")
    val SHEET_GROUP_ON: String get() = Tr.t("Headings like Today and Yesterday, for Last read and Oldest read")
    val SHEET_GROUP_OFF: String get() = Tr.t("One flat list")
    val SHEET_OPEN_OFFLINE: String get() = Tr.t("Open Downloaded History When Offline")
    val SHEET_OPEN_OFFLINE_NOTE: String get() = Tr.t("Start History on Downloaded when you have no connection.")
    val SHEET_OPEN_OFFLINE_TAG: String get() = Tr.t("history.sheet.offline")
    val SHEET_LIBRARY: String get() = Tr.t("Library")
    val SHEET_TYPE: String get() = Tr.t("Type")
    val SHEET_SOURCES: String get() = Tr.t("Sources")
    val SHEET_SHOW_FEWER: String get() = Tr.t("Show fewer sources")
    const val CHAPTERS_TITLE = "Which chapter?"
    const val CHAPTERS_CLOSEST = "Closest match"

    /** The count under the title. */
    fun titles(count: Int): String = if (count == 1) "1 title" else "$count titles"

    /** The sentence of the Undo offer after a removal of single chapters or titles. */
    fun removed(count: Int): String =
        if (count ==
            1
        ) {
            Tr.t("Removed 1 chapter from history")
        } else {
            Tr.f("Removed {0} chapters from history", count)
        }

    /** The sentence of the Undo offer after a clear. */
    fun cleared(count: Int): String =
        if (count ==
            1
        ) {
            Tr.t("Cleared 1 chapter from history")
        } else {
            Tr.f("Cleared {0} chapters from history", count)
        }

    /** What the toggle of a collapsed row says. */
    fun showOthers(count: Int): String = if (count == 1) Tr.t("Show 1 other chapter") else Tr.f("Show {0} other chapters", count)

    /** What the toggle of an expanded row says. */
    fun hideOthers(count: Int): String = if (count == 1) Tr.t("Hide 1 other chapter") else Tr.f("Hide {0} other chapters", count)

    /** The line of a flat row: source, chapter and how far it was read. */
    fun facts(
        source: String,
        chapter: String,
        percent: Int,
    ): String = "$source · $chapter · $percent% read"

    /** The caps line of a glass row. */
    fun sourceTime(
        source: String,
        time: String,
    ): String = "$source · $time"

    /** The percent chip of a glass row. */
    fun percent(percent: Int): String = "$percent%"

    /** A line of an other chapter under an expanded row. */
    fun subRow(
        chapter: String,
        percent: Int,
    ): String = "$chapter · $percent% read"

    /** A pill of the sheet: its word and how many titles it keeps. */
    fun pill(
        label: String,
        count: Int,
    ): String = "$label ($count)"

    fun showAllSources(count: Int): String = Tr.f("Show all sources ({0})", count)

    fun chaptersAmbiguous(
        saved: String,
        title: String,
    ): String = "\"$saved\" matches more than one chapter of $title. Pick the one to open."

    fun chaptersMissing(
        saved: String,
        title: String,
    ): String = "$title no longer lists \"$saved\". Pick a chapter to open."

    /** The header of a section. A month of another year carries its year. */
    fun bucket(bucket: RecencyBucket): String =
        when (bucket) {
            RecencyBucket.Today -> {
                Tr.t("Today")
            }

            RecencyBucket.Yesterday -> {
                Tr.t("Yesterday")
            }

            RecencyBucket.ThisWeek -> {
                Tr.t("This Week")
            }

            RecencyBucket.LastWeek -> {
                Tr.t("Last Week")
            }

            RecencyBucket.ThisMonth -> {
                Tr.t("This Month")
            }

            RecencyBucket.LastMonth -> {
                Tr.t("Last Month")
            }

            is RecencyBucket.Month -> {
                val name = monthName(bucket.month.coerceIn(FIRST_MONTH, LAST_MONTH))
                if (bucket.showYear) "$name ${bucket.year}" else name
            }
        }

    private fun monthName(month: Int): String =
        java.time.Month
            .of(month)
            .getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.getDefault())
            .replaceFirstChar { it.titlecase(java.util.Locale.getDefault()) }

    /** The word of an order in the sheet. */
    fun order(order: HistorySortOrder): String =
        when (order) {
            HistorySortOrder.LastRead -> Tr.t("Last read")
            HistorySortOrder.OldestRead -> Tr.t("Oldest read")
            HistorySortOrder.TitleAscending -> Tr.t("Title A to Z")
            HistorySortOrder.TitleDescending -> Tr.t("Title Z to A")
            HistorySortOrder.Progress -> Tr.t("Progress")
        }

    /** The word of a Library facet. */
    fun scope(scope: HistoryLibraryScope): String =
        when (scope) {
            HistoryLibraryScope.Any -> SHEET_LIBRARY
            HistoryLibraryScope.InLibrary -> Tr.t("In library")
            HistoryLibraryScope.NotInLibrary -> Tr.t("Not in library")
        }

    /** The word of a Type facet. */
    fun type(type: LibraryContentType): String =
        when (type) {
            LibraryContentType.All -> SHEET_TYPE
            LibraryContentType.Comics -> Tr.t("Comics")
            LibraryContentType.Novels -> Tr.t("Novels")
        }

    val DOWNLOADED: String get() = Tr.t("Downloaded")

    /** The word of a range in the Clear history menu. */
    fun clearRange(range: HistoryClearRange): String =
        when (range) {
            HistoryClearRange.Last2Hours -> "Last 2 hours"
            HistoryClearRange.Today -> "Today"
            HistoryClearRange.NotInLibrary -> "Not in library"
            HistoryClearRange.Everything -> "Everything"
        }

    /** What a range removes, said in the confirmation. */
    fun clearDetail(range: HistoryClearRange): String =
        when (range) {
            HistoryClearRange.Last2Hours -> "Everything read in the last two hours."
            HistoryClearRange.Today -> "Everything read since midnight."
            HistoryClearRange.NotInLibrary -> "Titles you have not saved to the library."
            HistoryClearRange.Everything -> "Your whole reading history."
        }
}
