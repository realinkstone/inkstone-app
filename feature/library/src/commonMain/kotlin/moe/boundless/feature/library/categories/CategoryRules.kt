package moe.boundless.feature.library.categories

import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode

/** The pure rules of Manage Categories and the assignment sheet (design section 5.2). */
internal object CategoryRules {
    /** The options of [category] that stay on the device, as one write takes them. */
    fun optionsOf(category: Category): CategoryOptions =
        CategoryOptions(category.trackUpdates, category.sortMode, category.sortDescending, category.showInLibrary)

    /**
     * [before] with the shelf's own sort set to [mode]. Custom order is ignored unless the shelf already has it: nothing here lets
     * a reader arrange titles, so only an import brings it, and it then keeps working. A direction means nothing for the Library's
     * own sort, for custom order or for a shuffle, so it is dropped there, as the Flutter edit sheet does.
     */
    fun withSort(
        before: CategoryOptions,
        mode: CategorySortMode,
        descending: Boolean,
    ): CategoryOptions {
        if (mode == CategorySortMode.CustomOrder && before.sortMode != CategorySortMode.CustomOrder) return before
        val directional =
            mode != CategorySortMode.LibraryDefault && mode != CategorySortMode.CustomOrder && mode != CategorySortMode.Random
        return before.copy(sortMode = mode, sortDescending = descending && directional)
    }

    /**
     * What tapping a row sets. A row that is none or some becomes all and a row that is all becomes none, judged from what the row
     * shows now: its [current] target, else what the titles already are. A target that only repeats what the titles already are is
     * no change, so it is null, and Save leaves that shelf alone.
     */
    fun toggled(
        membership: CategoryMembership,
        current: Boolean?,
    ): Boolean? {
        val shownAll = current ?: (membership == CategoryMembership.All)
        val wanted = !shownAll
        val unchanged =
            (wanted && membership == CategoryMembership.All) || (!wanted && membership == CategoryMembership.None)
        return if (unchanged) null else wanted
    }
}
