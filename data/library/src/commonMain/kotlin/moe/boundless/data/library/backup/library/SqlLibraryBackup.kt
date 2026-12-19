package moe.boundless.data.library.backup.library

import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.StoredNames
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.data.library.entries.toStored
import moe.boundless.data.library.sql.SeriesStats
import kotlin.time.Clock
import kotlin.uuid.Uuid

/**
 * [LibraryBackup] over the library tables (backup design 4.1, 5 and 6.3). A merge is one SQLite transaction on the io
 * dispatcher that reads the file's records from their sequence inside it, so a failure or a cancellation leaves the library as it
 * was. No query here is new but the ones of `LibraryBackup.sq`; the maintained columns of an inserted title come from
 * [SeriesStats], the only code that computes them.
 */
internal class SqlLibraryBackup(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    private val clock: Clock,
    private val newId: () -> String = { Uuid.random().toString() },
    private val stats: SeriesStats = SeriesStats(database),
) : LibraryBackup {
    private val access = LibraryBackupAccess(database, dispatchers, errorLog)
    private val export = LibraryExport(database)
    private val entries = database.libraryEntryEntityQueries
    private val shelves = database.libraryCategoryEntityQueries
    private val members = database.libraryEntryCategoryEntityQueries
    private val backup = database.libraryBackupQueries

    override suspend fun counts(): LibraryBackupCounts =
        access.scanOr("counting the library", LibraryBackupCounts(titles = 0, categories = 0)) {
            LibraryBackupCounts(
                titles = entries.countAll().executeAsOne().toInt(),
                categories = backup.countCategories().executeAsOne().toInt(),
            )
        }

    // One transaction for each page, so a page and its shelves agree; the next page starts after the last key, not an offset.
    override fun export(): Flow<Outcome<BackupLibraryPage>> =
        flow {
            var after: SeriesRef? = null
            while (true) {
                val cursor = after
                when (val read = access.read("reading a page of the library") { export.page(cursor) }) {
                    is Outcome.Failure -> {
                        emit(read)
                        return@flow
                    }

                    is Outcome.Success -> {
                        val page = read.value
                        if (page.isEmpty()) return@flow
                        emit(Outcome.Success(BackupLibraryPage(page)))
                        if (page.size < LibraryBackup.PAGE_SIZE) return@flow
                        after = page.last().series
                    }
                }
            }
        }

    override suspend fun categories(): Outcome<List<BackupCategory>> = access.read("reading the shelves") { export.categories() }

    override suspend fun preview(
        categories: List<BackupCategory>,
        library: Sequence<LibraryEntry>,
    ): Outcome<SectionPreview> {
        val stop = StopCheck(currentCoroutineContext()[Job]) { true }
        return access.scan("previewing a library restore") {
            // A preview mints no ids of its own, so it leaves the generator for the merge that follows.
            var placeholder = 0
            val plan = ShelfPlan.build(categories, existingShelves()) { "preview-${placeholder++}" }
            val saved = entries.selectAllKeys().executeAsList().toHashSet()
            // Nothing is written, so what this pass would put on a title is remembered here and read back with what is stored.
            val planned = HashMap<String, MutableSet<String>>()
            val rules = TitleRules(plan.remap, saved) { series -> storedShelves(series) + planned[libraryKey(series)].orEmpty() }
            val tally =
                LibraryPass(rules) { stop.ensureActive() }.run(library) { entry, verdict ->
                    when (verdict) {
                        is TitleVerdict.Add -> planned[libraryKey(entry.series)] = verdict.shelves.toHashSet()
                        is TitleVerdict.Gain -> planned.getOrPut(libraryKey(entry.series)) { HashSet() } += verdict.gained
                        TitleVerdict.Keep, TitleVerdict.Unreadable -> Unit
                    }
                }
            result(tally, plan).asPreview()
        }
    }

    override suspend fun merge(
        categories: List<BackupCategory>,
        library: Sequence<LibraryEntry>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<LibraryMerge> {
        val stop = StopCheck(currentCoroutineContext()[Job], isActive)
        return access.write("restoring the library") {
            val now = clock.now().toEpochMilliseconds()
            val plan = ShelfPlan.build(categories, existingShelves(), newId)
            createShelves(plan, now)
            val saved = entries.selectAllKeys().executeAsList().toHashSet()
            val rules = TitleRules(plan.remap, saved, ::storedShelves)
            var reported = 0
            val tally =
                LibraryPass(rules) { done ->
                    stop.ensureActive()
                    if (done != reported) {
                        reported = done
                        onProgress(done)
                    }
                }.run(library) { entry, verdict ->
                    when (verdict) {
                        is TitleVerdict.Add -> add(entry, verdict.shelves)
                        is TitleVerdict.Gain -> gain(entry.series, verdict.gained, now)
                        TitleVerdict.Keep, TitleVerdict.Unreadable -> Unit
                    }
                }
            placeMembers(plan)
            result(tally, plan)
        }
    }

    // Titles named by their list key come first, so a source wide answer only fills what is still empty.
    override suspend fun fillMedium(media: Map<String, SourceMedium>): Outcome<Int> =
        access.write("filling in the type of the restored titles") {
            var filled = 0L
            for ((key, medium) in media) {
                val series = seriesOfLibraryKey(key) ?: continue
                filled += backup.fillTitleMedium(StoredNames.of(medium), series.sourceId, series.mangaId).value
            }
            for ((key, medium) in media) {
                if (':' in key) continue
                filled += backup.fillSourceMedium(StoredNames.of(medium), key).value
            }
            filled.toInt()
        }

    private fun result(
        tally: LibraryTally,
        plan: ShelfPlan,
    ): LibraryMerge =
        LibraryMerge(
            titlesAdded = tally.added,
            titlesUpdated = tally.updated,
            titlesUnchanged = tally.unchanged,
            categoriesAdded = plan.created.size,
            unreadable = tally.unreadable + plan.unreadable,
            categoryRemap = plan.remap,
        )

    private fun existingShelves(): List<ExistingShelf> = shelves.selectAll().executeAsList().map { ExistingShelf(it.id, it.nameKey) }

    private fun storedShelves(series: SeriesRef): Set<String> =
        members.selectCategoryIdsFor(series.sourceId, series.mangaId).executeAsList().toSet()

    // The new shelves go after the ones here, in the order the plan made, with the options of the file.
    private fun createShelves(
        plan: ShelfPlan,
        now: Long,
    ) {
        val first = shelves.nextSortOrder().executeAsOne()
        for ((place, shelf) in plan.created.withIndex()) {
            val category = shelf.record.category
            shelves.insertCategory(
                id = shelf.id,
                name = shelf.name,
                nameKey = shelf.nameKey,
                sortOrder = first + place,
                updatedAtEpochMillis = now,
                trackUpdates = category.trackUpdates.toStored(),
                sortMode = category.sortMode.storedName,
                sortDescending = category.sortDescending.toStored(),
                showInLibrary = category.showInLibrary.toStored(),
            )
        }
    }

    private fun add(
        entry: LibraryEntry,
        shelfIds: Set<String>,
    ) {
        val series = entry.series
        entries.insertRestored(entry, stats.compute(series, entry.knownTotal()))
        for (id in shelfIds) members.insertMembership(id, series.sourceId, series.mangaId, null)
    }

    // A title that gained a shelf is a title that changed, as the Flutter store touches it.
    private fun gain(
        series: SeriesRef,
        gained: Set<String>,
        now: Long,
    ) {
        for (id in gained) members.insertMembership(id, series.sourceId, series.mangaId, null)
        entries.touch(now, series.sourceId, series.mangaId)
    }

    // Positions are dense and for members only, in the file's list order, as the shelf editor numbers them. Only a shelf created
    // here is placed: a shelf that was here keeps its own order.
    private fun placeMembers(plan: ShelfPlan) {
        for (shelf in plan.created) {
            var place = 0L
            for (key in shelf.record.manualOrder.distinct()) {
                val series = seriesOfLibraryKey(key) ?: continue
                if (backup.isMember(shelf.id, series.sourceId, series.mangaId).executeAsOne() == 0L) continue
                members.setPosition(place++, shelf.id, series.sourceId, series.mangaId)
            }
        }
    }
}
