package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySummary

/**
 * The shelves and which titles are on them. A title can be on any number of shelves, including none, which the Library tab
 * calls Uncategorized. Names are unique ignoring case. A refusal comes back as `AppError.InvalidInput` with the text of
 * [moe.boundless.core.model.library.CategoryNames].
 */
public interface CategoryRepository {
    /** Every shelf in the order of the rail, with how many titles are on it, now and after every change. */
    public val summaries: Flow<List<CategorySummary>>

    /** How many saved titles are on no shelf, now and after every change. */
    public val uncategorizedCount: Flow<Int>

    /** Creates a shelf at the end of the rail. */
    public suspend fun create(name: String): Outcome<Category>

    /** Renames a shelf. Its own name again is allowed. */
    public suspend fun rename(
        id: String,
        name: String,
    ): Outcome<Category>

    /** Deletes a shelf and every membership of it. The titles stay saved. */
    public suspend fun delete(id: String): Outcome<Unit>

    /** Sets the rail order to [orderedIds]. A shelf missing from the list keeps its place after the listed ones. */
    public suspend fun reorder(orderedIds: List<String>): Outcome<Unit>

    /** Saves the options of a shelf that stay on this device (update checks, sort, rail tab). */
    public suspend fun setOptions(
        id: String,
        options: CategoryOptions,
    ): Outcome<Unit>

    /** Records the order the reader gave the titles of a shelf, first to last. Titles not listed become unplaced. */
    public suspend fun setOrder(
        id: String,
        ordered: List<SeriesRef>,
    ): Outcome<Unit>

    /** The ids of the shelves [series] is on, now and after every change. */
    public fun observeShelves(series: SeriesRef): Flow<Set<String>>

    /** For each shelf, whether none, some or all of [series] are on it. Drives the tri state sheet. */
    public suspend fun membership(series: Collection<SeriesRef>): Outcome<Map<String, CategoryMembership>>

    /**
     * Files [series] on the shelves of [add] and takes them off the shelves of [remove], in one transaction. A title that is
     * not saved is skipped. Success carries how many titles changed.
     */
    public suspend fun assign(
        series: Collection<SeriesRef>,
        add: Set<String>,
        remove: Set<String>,
    ): Outcome<Int>
}
