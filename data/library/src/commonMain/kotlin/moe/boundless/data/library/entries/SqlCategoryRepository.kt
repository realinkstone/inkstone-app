package moe.boundless.data.library.entries

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryNames
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.data.library.CategoryRepository
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * [CategoryRepository] over `libraryCategoryEntity` and `libraryEntryCategoryEntity`. A name is unique ignoring case and
 * surrounding spaces (a unique index on the lower case name backs the check), a title can be on any number of shelves, and
 * every edit of more than one row is one transaction. The options that stay on the device never move a shelf's update time;
 * a change of a title's shelves moves the title's, as the Flutter store does.
 */
internal class SqlCategoryRepository(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    private val clock: Clock,
    private val newId: () -> String = { Uuid.random().toString() },
) : CategoryRepository {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val categories = database.libraryCategoryEntityQueries
    private val members = database.libraryEntryCategoryEntityQueries
    private val entries = database.libraryEntryEntityQueries

    override val summaries: Flow<List<CategorySummary>> =
        access.guarded(
            what = "watching the shelves",
            fallback = emptyList(),
            source =
                combine(
                    categories.selectAll().asFlow().mapToList(access.io),
                    members.selectCounts().asFlow().mapToList(access.io),
                ) { rows, counts ->
                    val sizes = counts.associate { it.categoryId to it.titleCount.toInt() }
                    rows.map { CategorySummary(it.toCategory(), sizes[it.id] ?: 0) }
                }.distinctUntilChanged(),
        )

    override val uncategorizedCount: Flow<Int> =
        access.guarded(
            what = "counting the titles on no shelf",
            fallback = 0,
            source =
                members
                    .countUncategorized()
                    .asFlow()
                    .mapToOne(access.io)
                    .map { it.toInt() }
                    .distinctUntilChanged(),
        )

    override suspend fun create(name: String): Outcome<Category> {
        emptyRefusal(name)?.let { return it }
        return access.outcomeOf("creating a shelf") {
            duplicateRefusal(name, exceptId = null)?.let { return@outcomeOf it }
            val id = newId()
            val now = clock.now().toEpochMilliseconds()
            categories.insertCategory(
                id = id,
                name = CategoryNames.clean(name),
                nameKey = CategoryNames.key(name),
                sortOrder = categories.nextSortOrder().executeAsOne(),
                updatedAtEpochMillis = now,
                trackUpdates = true.toStored(),
                sortMode = CategorySortMode.LibraryDefault.storedName,
                sortDescending = false.toStored(),
                showInLibrary = true.toStored(),
            )
            Outcome.Success(categories.selectById(id).executeAsOne().toCategory())
        }
    }

    override suspend fun rename(
        id: String,
        name: String,
    ): Outcome<Category> {
        emptyRefusal(name)?.let { return it }
        return access.outcomeOf("renaming a shelf") {
            duplicateRefusal(name, exceptId = id)?.let { return@outcomeOf it }
            if (categories.selectById(id).executeAsOneOrNull() == null) return@outcomeOf Outcome.Failure(AppError.NotFound(GONE_MESSAGE))
            categories.rename(CategoryNames.clean(name), CategoryNames.key(name), clock.now().toEpochMilliseconds(), id)
            Outcome.Success(categories.selectById(id).executeAsOne().toCategory())
        }
    }

    // The Flutter store stripped the id from every title and touched each one, so those titles get a new update time too.
    override suspend fun delete(id: String): Outcome<Unit> =
        access.outcome("deleting a shelf") {
            val now = clock.now().toEpochMilliseconds()
            for (title in members.selectMembersOf(id).executeAsList()) entries.touch(now, title.sourceId, title.mangaId)
            members.deleteForCategory(id)
            categories.deleteById(id)
        }

    // Only a shelf whose place changes gets a new update time, as in the Flutter store.
    override suspend fun reorder(orderedIds: List<String>): Outcome<Unit> =
        access.outcome("arranging the shelves") {
            val current = categories.selectAll().executeAsList()
            val known = current.mapTo(HashSet()) { it.id }
            val listed = orderedIds.distinct().filter { it in known }
            val listedSet = listed.toSet()
            val target = listed + current.map { it.id }.filter { it !in listedSet }
            val placeOf = current.associate { it.id to it.sortOrder }
            val now = clock.now().toEpochMilliseconds()
            for ((place, id) in target.withIndex()) {
                if (placeOf[id] != place.toLong()) categories.setSortOrder(place.toLong(), now, id)
            }
        }

    override suspend fun setOptions(
        id: String,
        options: CategoryOptions,
    ): Outcome<Unit> =
        access.outcome("saving the options of a shelf") {
            categories.setOptions(
                trackUpdates = options.trackUpdates.toStored(),
                sortMode = options.sortMode.storedName,
                sortDescending = options.sortDescending.toStored(),
                showInLibrary = options.showInLibrary.toStored(),
                id = id,
            )
        }

    override suspend fun setOrder(
        id: String,
        ordered: List<SeriesRef>,
    ): Outcome<Unit> =
        access.outcome("saving the order of a shelf") {
            val onShelf = members.selectMembersOf(id).executeAsList().mapTo(HashSet()) { SeriesRef(it.sourceId, it.mangaId) }
            members.clearPositions(id)
            var place = 0L
            for (title in ordered.distinct().filter { it in onShelf }) members.setPosition(place++, id, title.sourceId, title.mangaId)
        }

    override fun observeShelves(series: SeriesRef): Flow<Set<String>> =
        access.guarded(
            what = "watching the shelves of a title",
            fallback = emptySet(),
            source =
                members
                    .selectCategoryIdsFor(series.sourceId, series.mangaId)
                    .asFlow()
                    .mapToList(access.io)
                    .map { it.toSet() }
                    .distinctUntilChanged(),
        )

    override suspend fun membership(series: Collection<SeriesRef>): Outcome<Map<String, CategoryMembership>> =
        access.outcome("reading the shelves of titles") {
            val saved = series.distinct().filter { entries.isSaved(it.sourceId, it.mangaId).executeAsOne() > 0L }
            val filed = HashMap<String, Int>()
            for (title in saved) {
                for (shelf in members.selectCategoryIdsFor(title.sourceId, title.mangaId).executeAsList()) {
                    filed[shelf] = (filed[shelf] ?: 0) + 1
                }
            }
            categories.selectAll().executeAsList().associate { shelf ->
                val count = filed[shelf.id] ?: 0
                shelf.id to
                    when {
                        count == 0 -> CategoryMembership.None
                        count == saved.size -> CategoryMembership.All
                        else -> CategoryMembership.Some
                    }
            }
        }

    // A shelf that is gone is never filed into, and a shelf on both lists is taken off.
    override suspend fun assign(
        series: Collection<SeriesRef>,
        add: Set<String>,
        remove: Set<String>,
    ): Outcome<Int> =
        access.outcome("filing titles on shelves") {
            val now = clock.now().toEpochMilliseconds()
            val live = categories.selectAll().executeAsList().mapTo(HashSet()) { it.id }
            val wanted = add.filter { it in live }
            var changed = 0
            for (title in series.distinct()) {
                if (entries.isSaved(title.sourceId, title.mangaId).executeAsOne() == 0L) continue
                val before = members.selectCategoryIdsFor(title.sourceId, title.mangaId).executeAsList().toSet()
                val after = (before + wanted) - remove
                if (after == before) continue
                for (id in after - before) members.insertMembership(id, title.sourceId, title.mangaId, null)
                for (id in before - after) members.deleteMembership(id, title.sourceId, title.mangaId)
                entries.touch(now, title.sourceId, title.mangaId)
                changed++
            }
            changed
        }

    private fun emptyRefusal(name: String): Outcome.Failure? =
        if (CategoryNames.clean(name).isEmpty()) Outcome.Failure(AppError.InvalidInput(CategoryNames.EMPTY_MESSAGE)) else null

    /** Another shelf's name is refused; the shelf [exceptId]'s own name is allowed. Reads the database, so it runs in the transaction. */
    private fun duplicateRefusal(
        name: String,
        exceptId: String?,
    ): Outcome.Failure? {
        val other = categories.selectByNameKey(CategoryNames.key(name)).executeAsOneOrNull()
        if (other != null && other.id != exceptId) return Outcome.Failure(AppError.InvalidInput(CategoryNames.duplicateMessage(name)))
        return null
    }

    private companion object {
        const val GONE_MESSAGE: String = "That category is gone."
    }
}
