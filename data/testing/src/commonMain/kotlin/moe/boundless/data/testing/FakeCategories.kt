package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryNames
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.data.library.CategoryRepository

/** The shelves over a [FakeLibraryStore]: [CategoryRepository] with the refusals and the tri state of the database. */
internal class FakeCategories(
    private val store: FakeLibraryStore,
) : CategoryRepository {
    override val summaries: Flow<List<CategorySummary>> =
        combine(store.shelfList, store.shelves) { list, filed ->
            list.sortedBy { it.sortOrder }.map { category -> CategorySummary(category, filed.values.count { category.id in it }) }
        }

    override val uncategorizedCount: Flow<Int> =
        combine(store.titles, store.shelves) { saved, filed -> saved.keys.count { filed[it].isNullOrEmpty() } }

    override suspend fun create(name: String): Outcome<Category> {
        store.failWith?.let { return Outcome.Failure(it) }
        refusal(name, exceptId = null)?.let { return Outcome.Failure(it) }
        val category =
            Category(
                id = "cat-${store.nextId++}",
                name = CategoryNames.clean(name),
                sortOrder = (store.shelfList.value.maxOfOrNull { it.sortOrder } ?: -1) + 1,
                updatedAtEpochMillis = store.clock(),
            )
        store.shelfList.value = store.shelfList.value + category
        store.tick()
        return Outcome.Success(category)
    }

    override suspend fun rename(
        id: String,
        name: String,
    ): Outcome<Category> {
        store.failWith?.let { return Outcome.Failure(it) }
        refusal(name, exceptId = id)?.let { return Outcome.Failure(it) }
        val current =
            store.shelfList.value.firstOrNull { it.id == id } ?: return Outcome.Failure(AppError.NotFound("That category is gone."))
        val renamed = current.copy(name = CategoryNames.clean(name), updatedAtEpochMillis = store.clock())
        store.shelfList.value = store.shelfList.value.map { if (it.id == id) renamed else it }
        store.tick()
        return Outcome.Success(renamed)
    }

    override suspend fun delete(id: String): Outcome<Unit> {
        store.failWith?.let { return Outcome.Failure(it) }
        store.shelfList.value = store.shelfList.value.filterNot { it.id == id }
        store.shelves.value =
            store.shelves.value
                .mapValues { (_, ids) -> ids - id }
                .filterValues { it.isNotEmpty() }
        store.placed.value = store.placed.value - id
        store.tick()
        return Outcome.Success(Unit)
    }

    override suspend fun reorder(orderedIds: List<String>): Outcome<Unit> {
        store.failWith?.let { return Outcome.Failure(it) }
        val listed = orderedIds.distinct().filter { id -> store.shelfList.value.any { it.id == id } }
        val rest =
            store.shelfList.value
                .sortedBy { it.sortOrder }
                .map { it.id }
                .filter { it !in listed }
        val position = (listed + rest).withIndex().associate { (index, id) -> id to index }
        store.shelfList.value = store.shelfList.value.map { it.copy(sortOrder = position.getValue(it.id)) }
        store.tick()
        return Outcome.Success(Unit)
    }

    override suspend fun setOptions(
        id: String,
        options: CategoryOptions,
    ): Outcome<Unit> {
        store.failWith?.let { return Outcome.Failure(it) }
        store.shelfList.value =
            store.shelfList.value.map {
                if (it.id != id) {
                    it
                } else {
                    it.copy(
                        trackUpdates = options.trackUpdates,
                        sortMode = options.sortMode,
                        sortDescending = options.sortDescending,
                        showInLibrary = options.showInLibrary,
                    )
                }
            }
        store.tick()
        return Outcome.Success(Unit)
    }

    override suspend fun setOrder(
        id: String,
        ordered: List<SeriesRef>,
    ): Outcome<Unit> {
        store.failWith?.let { return Outcome.Failure(it) }
        store.placed.value = store.placed.value + (id to ordered)
        store.tick()
        return Outcome.Success(Unit)
    }

    override fun observeShelves(series: SeriesRef): Flow<Set<String>> = store.shelves.map { it[series].orEmpty() }.distinctUntilChanged()

    override suspend fun membership(series: Collection<SeriesRef>): Outcome<Map<String, CategoryMembership>> {
        val saved = series.filter { it in store.titles.value }
        val result =
            store.shelfList.value.associate { category ->
                val filed = saved.count { category.id in store.shelves.value[it].orEmpty() }
                category.id to
                    when {
                        filed == 0 -> CategoryMembership.None
                        filed == saved.size -> CategoryMembership.All
                        else -> CategoryMembership.Some
                    }
            }
        return Outcome.Success(result)
    }

    override suspend fun assign(
        series: Collection<SeriesRef>,
        add: Set<String>,
        remove: Set<String>,
    ): Outcome<Int> {
        store.failWith?.let { return Outcome.Failure(it) }
        var changed = 0
        var filedNext = store.shelves.value
        var titlesNext = store.titles.value
        for (one in series) {
            val stored = titlesNext[one] ?: continue
            val before = filedNext[one].orEmpty()
            val after = (before + add) - remove
            if (after == before) continue
            filedNext = if (after.isEmpty()) filedNext - one else filedNext + (one to after)
            // A change of shelves moves the title's updated time, as the Flutter store does; pinning and counts do not.
            titlesNext = titlesNext + (one to stored.copy(entry = stored.entry.copy(updatedAtEpochMillis = store.clock())))
            changed++
        }
        store.shelves.value = filedNext
        store.titles.value = titlesNext
        store.tick()
        return Outcome.Success(changed)
    }

    private fun refusal(
        name: String,
        exceptId: String?,
    ): AppError.InvalidInput? {
        val clean = CategoryNames.clean(name)
        if (clean.isEmpty()) return AppError.InvalidInput(CategoryNames.EMPTY_MESSAGE)
        val key = CategoryNames.key(clean)
        if (store.shelfList.value.any { it.id != exceptId && CategoryNames.key(it.name) == key }) {
            return AppError.InvalidInput(CategoryNames.duplicateMessage(clean))
        }
        return null
    }
}
