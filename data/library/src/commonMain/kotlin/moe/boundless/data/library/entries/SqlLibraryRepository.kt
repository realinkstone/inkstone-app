package moe.boundless.data.library.entries

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.ObservationResult
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.sql.SeriesStats
import kotlin.time.Clock

/**
 * [LibraryRepository] over the `libraryEntryEntity` table and its children (design section 7). One row per saved title keyed
 * by source and manga id, and every bulk edit is one transaction, so a failing step leaves nothing half done. The maintained
 * counts are written through [SeriesStats] and [ChapterCounts][moe.boundless.core.model.library.ChapterCounts] only.
 */
internal class SqlLibraryRepository(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    private val clock: Clock,
    private val stats: SeriesStats = SeriesStats(database),
) : LibraryRepository {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val entries = database.libraryEntryEntityQueries
    private val shelves = database.libraryEntryCategoryEntityQueries
    private val categories = database.libraryCategoryEntityQueries
    private val estimates = database.releaseEstimateEntityQueries
    private val tombstones = database.libraryTombstoneEntityQueries
    private val links = database.libraryLinkedSourceEntityQueries
    private val snapshots = database.seriesSnapshotEntityQueries
    private val writer = ObservationWriter(database, stats)

    override fun observeSaved(series: SeriesRef): Flow<Boolean> =
        access.guarded(
            what = "watching whether a title is saved",
            fallback = false,
            source =
                entries
                    .isSaved(series.sourceId, series.mangaId)
                    .asFlow()
                    .mapToOne(access.io)
                    .map { it > 0L }
                    .distinctUntilChanged(),
        )

    override fun observeCount(): Flow<Int> =
        access.guarded(
            what = "counting the saved titles",
            fallback = 0,
            source =
                entries
                    .countAll()
                    .asFlow()
                    .mapToOne(access.io)
                    .map { it.toInt() }
                    .distinctUntilChanged(),
        )

    // A pin, a read mark or a check rewrites the table and leaves the set as it was, and the set is what History asks for.
    override fun observeSavedKeys(): Flow<Set<String>> =
        access.guarded(
            what = "reading the saved titles",
            fallback = emptySet(),
            source =
                entries
                    .selectAllKeys()
                    .asFlow()
                    .mapToList(access.io)
                    .map { it.toHashSet<String>() }
                    .distinctUntilChanged(),
        )

    override suspend fun get(series: SeriesRef): LibraryEntry? =
        access.read("reading a saved title", null) {
            entries.selectByKey(series.sourceId, series.mangaId).executeAsOneOrNull()?.toEntry(shelfIds(series))
        }

    override suspend fun add(entry: NewLibraryEntry): Outcome<LibraryEntry> =
        access.outcome("saving a title") {
            val series = entry.series
            val saved = entries.selectByKey(series.sourceId, series.mangaId).executeAsOneOrNull()
            if (saved != null) return@outcome saved.toEntry(shelfIds(series))
            entries.insertNew(entry, stats.compute(series, entry.knownChapterCount), clock.now().toEpochMilliseconds())
            for (id in entry.categoryIds.filter(::shelfExists)) shelves.insertMembership(id, series.sourceId, series.mangaId, null)
            entries.selectByKey(series.sourceId, series.mangaId).executeAsOne().toEntry(shelfIds(series))
        }

    override suspend fun remove(series: Collection<SeriesRef>): Outcome<Int> =
        access.outcome("removing titles") {
            var removed = 0
            for (one in series.distinct()) {
                if (!isSaved(one)) continue
                links.deleteForOwner(one.sourceId, one.mangaId)
                shelves.deleteForTitle(one.sourceId, one.mangaId)
                estimates.delete(one.sourceId, one.mangaId)
                entries.deleteByKey(one.sourceId, one.mangaId)
                tombstones.upsert(one.sourceId, one.mangaId, clock.now().toEpochMilliseconds())
                removed++
            }
            removed
        }

    // Pinning stays on the device, so `updatedAtEpochMillis` does not move.
    override suspend fun setPinned(
        series: Collection<SeriesRef>,
        pinned: Boolean,
    ): Outcome<Int> =
        access.outcome("pinning titles") {
            val wanted = if (pinned) 1L else 0L
            var changed = 0
            for (one in series.distinct()) {
                val current = entries.selectPinned(one.sourceId, one.mangaId).executeAsOneOrNull() ?: continue
                if (current == wanted) continue
                entries.setPinned(wanted, one.sourceId, one.mangaId)
                changed++
            }
            changed
        }

    override suspend fun applyObservations(
        observations: List<ChapterObservation>,
        checkedAtEpochMillis: Long,
    ): Outcome<ObservationResult> =
        access.outcome("saving what an update check found") {
            val arrivals = mutableListOf<NewChapterArrival>()
            var changed = 0
            for (observation in observations) {
                val applied = writer.apply(observation, checkedAtEpochMillis) ?: continue
                applied.arrival?.let { arrivals += it }
                if (applied.changed) changed++
            }
            ObservationResult(arrivals = arrivals, changedTitles = changed)
        }

    override suspend fun markChecked(
        series: Collection<SeriesRef>,
        checkedAtEpochMillis: Long,
    ): Outcome<Unit> =
        access.outcome("recording an update check") {
            for (one in series.distinct()) entries.markChecked(checkedAtEpochMillis, one.sourceId, one.mangaId)
        }

    override suspend fun noteViewed(
        series: SeriesRef,
        count: Int,
    ): Outcome<Unit> = access.outcome("recording a viewed chapter list") { writer.view(series, count) }

    override suspend fun clearAllNewChapters(): Outcome<Int> =
        access.outcome("clearing the new chapter counts") {
            val had = entries.countWithNewChapters().executeAsOne().toInt()
            if (had > 0) entries.clearAllNewChapters()
            had
        }

    override suspend fun updateCandidates(): Outcome<List<UpdateCandidate>> =
        access.outcome("listing the titles to check") {
            val shelvesOf = HashMap<String, MutableList<String>>()
            for (row in shelves.selectAllMemberships().executeAsList()) {
                shelvesOf.getOrPut(row.libraryKey) { ArrayList(1) } += row.categoryId
            }
            // Which titles the device keeps a chapter list of: a saved title without one is asked once, whatever the skip rules say.
            val kept = snapshots.selectKeptListKeys().executeAsList().toHashSet()
            entries.selectUpdateCandidates().executeAsList().map { row ->
                val key = libraryKey(SeriesRef(row.sourceId, row.mangaId))
                row.toCandidate(shelvesOf[key].orEmpty(), hasChapterList = key in kept)
            }
        }

    private fun isSaved(series: SeriesRef): Boolean = entries.isSaved(series.sourceId, series.mangaId).executeAsOne() > 0L

    private fun shelfExists(id: String): Boolean = categories.selectById(id).executeAsOneOrNull() != null

    private fun shelfIds(series: SeriesRef): Set<String> =
        shelves.selectCategoryIdsFor(series.sourceId, series.mangaId).executeAsList().toSet()
}
