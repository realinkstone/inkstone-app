package moe.boundless.ui.app.library

import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.feature.library.CategoryRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.categories_sort_custom
import moe.boundless.ui.app.resources.categories_sort_default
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
import org.jetbrains.compose.resources.StringResource

/** What a shelf's second line says: its count, and the two notes. */
internal data class RowStatus(
    val titleCount: Int,
    val hidden: Boolean,
    val notChecked: Boolean,
)

/** What the sort row of a shelf says: the mode, and the direction when the mode has one (true is descending). */
internal data class SortSummary(
    val mode: CategorySortMode,
    val descending: Boolean?,
)

/** The rules of Manage Categories. */
internal object CategoriesRules {
    /** The line under a shelf's name: the count, "Hidden", "Not checked". */
    fun statusOf(row: CategoryRow): RowStatus = RowStatus(row.titleCount, hidden = !row.showInLibrary, notChecked = !row.trackUpdates)

    /** Whether the Move up action applies to the row at [index]. */
    fun canMoveUp(index: Int): Boolean = index > 0

    /** Whether the Move down action applies to the row at [index] of [count]. */
    fun canMoveDown(
        index: Int,
        count: Int,
    ): Boolean = index in 0 until count - 1

    /** The order after moving [id] by [delta] places, or null when that is off the list or [id] is not in it. */
    fun movedBy(
        ids: List<String>,
        id: String,
        delta: Int,
    ): List<String>? {
        val from = ids.indexOf(id)
        val to = from + delta
        if (from < 0 || to < 0 || to >= ids.size) return null
        val next = ids.toMutableList()
        next.add(to, next.removeAt(from))
        return next
    }

    /** The modes the sort sheet lists: the offered ones, and Custom Order too for a shelf that has it from an import. */
    fun sortChoices(current: CategorySortMode): List<CategorySortMode> =
        if (current ==
            CategorySortMode.CustomOrder
        ) {
            listOf(CategorySortMode.CustomOrder) + CategorySortMode.offered
        } else {
            CategorySortMode.offered
        }

    /** Whether [mode] has a direction to choose: the Library default follows the Library and a shuffle has none. */
    fun hasDirection(mode: CategorySortMode): Boolean = mode != CategorySortMode.LibraryDefault && mode != CategorySortMode.Random

    /** The summary of a shelf's sort. */
    fun summaryOf(row: CategoryRow): SortSummary = SortSummary(row.sortMode, if (hasDirection(row.sortMode)) row.sortDescending else null)

    /** The Show All tab row explains itself while the tab is off and no shelf is shown, because the rail then shows it anyway. */
    fun allTabNote(
        showAllTab: Boolean,
        rows: List<CategoryRow>,
    ): Boolean = !showAllTab && rows.none { it.showInLibrary }

    /** The add field empties when a shelf was added. */
    fun shouldClearAddField(
        previousCount: Int,
        count: Int,
    ): Boolean = count > previousCount

    /** Whether a rename that sent [submitted] has gone through: the shelf now has that name. A refusal keeps the dialog open. */
    fun renameDone(
        currentName: String?,
        submitted: String?,
    ): Boolean = submitted != null && currentName == submitted

    /** The name a rename sends: trimmed, as the store keeps it. Null when it would change nothing. */
    fun renameSubmission(
        typed: String,
        currentName: String,
    ): String? {
        val name = typed.trim()
        return if (name == currentName) null else name
    }

    /** The word for a sort mode. */
    fun label(mode: CategorySortMode): StringResource =
        when (mode) {
            CategorySortMode.LibraryDefault -> Res.string.categories_sort_default
            CategorySortMode.CustomOrder -> Res.string.categories_sort_custom
            CategorySortMode.Title -> Res.string.library_sort_title
            CategorySortMode.DateAdded -> Res.string.library_sort_date_added
            CategorySortMode.LastRead -> Res.string.library_sort_last_read
            CategorySortMode.ChapterCount -> Res.string.library_sort_chapter_count
            CategorySortMode.TrackerScore -> Res.string.library_sort_tracker_score
            CategorySortMode.LatestUpdated -> Res.string.library_sort_latest_updated
            CategorySortMode.Random -> Res.string.library_sort_random
            CategorySortMode.UnreadCount -> Res.string.library_sort_unread_count
            CategorySortMode.ReadingProgress -> Res.string.library_sort_reading_progress
            CategorySortMode.NewChapters -> Res.string.library_sort_new_chapters
        }
}
