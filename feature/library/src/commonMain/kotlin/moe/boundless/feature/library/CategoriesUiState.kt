package moe.boundless.feature.library

import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategorySortMode

/** One shelf of the Manage Categories screen. */
public data class CategoryRow(
    val id: String,
    val name: String,
    val titleCount: Int,
    val trackUpdates: Boolean,
    val sortMode: CategorySortMode,
    val sortDescending: Boolean,
    val showInLibrary: Boolean,
)

/** Everything the Manage Categories screen shows. */
public data class CategoriesUiState(
    val isLoaded: Boolean = false,
    /** In the order of the rail. */
    val categories: List<CategoryRow> = emptyList(),
    /** Titles on no shelf. */
    val uncategorizedCount: Int = 0,
    /** Whether the rail offers an All chip. */
    val showAllTab: Boolean = true,
    /** The refusal of the last create or rename, in the words of the Flutter store. Cleared by the next event that succeeds. */
    val inputError: String? = null,
    val error: ScreenError? = null,
    val message: UserMessage? = null,
)

/** What the reader can do on the Manage Categories screen. */
public sealed interface CategoriesEvent {
    /** Creates a shelf at the end. A refusal (empty, duplicate) is [CategoriesUiState.inputError]. */
    public data class Create(
        val name: String,
    ) : CategoriesEvent

    /** Renames a shelf. A refusal is [CategoriesUiState.inputError]. */
    public data class Rename(
        val id: String,
        val name: String,
    ) : CategoriesEvent

    /** Deletes the shelf. Its titles stay saved. The view confirms first. */
    public data class Delete(
        val id: String,
    ) : CategoriesEvent

    /** The whole rail order after a drag. */
    public data class Reorder(
        val orderedIds: List<String>,
    ) : CategoriesEvent

    /** Includes a shelf in the update checks, or leaves it out. */
    public data class SetTrackUpdates(
        val id: String,
        val enabled: Boolean,
    ) : CategoriesEvent

    /** Shows a shelf in the Library rail, or hides it. */
    public data class SetShowInLibrary(
        val id: String,
        val shown: Boolean,
    ) : CategoriesEvent

    /** The shelf's own sort. The dialog offers `CategorySortMode.offered`; [CategorySortMode.CustomOrder] is ignored unless the shelf has it. */
    public data class SetSort(
        val id: String,
        val mode: CategorySortMode,
        val descending: Boolean,
    ) : CategoriesEvent

    /** Shows the All chip in the rail, or hides it. */
    public data class SetShowAllTab(
        val shown: Boolean,
    ) : CategoriesEvent

    /** The view shows no refusal any more. */
    public data object ClearInputError : CategoriesEvent

    /** The view showed message [id] once. */
    public data class MessageShown(
        val id: Long,
    ) : CategoriesEvent
}

/** One shelf of the assignment sheet, with whether the titles being filed are on it. */
public data class AssignRow(
    val id: String,
    val name: String,
    /** None, some or all of the titles are on the shelf now. */
    val membership: CategoryMembership,
    /** What Save will make of it: true files every title on it, false takes every title off it, null leaves it as it is. */
    val target: Boolean?,
)

/** Everything the assignment sheet shows. */
public data class CategoryAssignUiState(
    val isLoaded: Boolean = false,
    /** How many titles are being filed. */
    val titleCount: Int = 0,
    val rows: List<AssignRow> = emptyList(),
    val inputError: String? = null,
    val isSaving: Boolean = false,
    /** Save finished: the view closes the sheet. */
    val done: Boolean = false,
    val error: ScreenError? = null,
)

/** What the reader can do in the assignment sheet. */
public sealed interface CategoryAssignEvent {
    /** Taps a shelf: none or some becomes all, all becomes none. */
    public data class Toggle(
        val id: String,
    ) : CategoryAssignEvent

    /** Creates a shelf and ticks it. */
    public data class CreateAndTick(
        val name: String,
    ) : CategoryAssignEvent

    /** Files and unfiles the titles as ticked, in one transaction. */
    public data object Save : CategoryAssignEvent

    /** The view shows no refusal any more. */
    public data object ClearInputError : CategoryAssignEvent
}
