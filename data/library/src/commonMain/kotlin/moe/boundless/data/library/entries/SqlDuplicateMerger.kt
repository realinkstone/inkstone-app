package moe.boundless.data.library.entries

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.StoredNames
import moe.boundless.core.model.library.duplicates.DuplicateCandidate
import moe.boundless.core.model.library.duplicates.DuplicateMergeRequest
import moe.boundless.core.model.library.duplicates.MergeReceipt
import moe.boundless.core.model.library.duplicates.MergeSummary
import moe.boundless.core.model.library.duplicates.TitleWeight
import moe.boundless.data.library.DuplicateMerger
import moe.boundless.data.library.backup.library.insertRestored
import moe.boundless.data.library.backup.library.knownTotal
import moe.boundless.data.library.sql.SeriesStats
import kotlin.time.Clock

private const val LOCAL_SOURCE = "local"
private const val NO_SCORE = -1.0

/** [DuplicateMerger] over the library tables and the ledger row of 12.sqm. A merge and an undo are each one transaction. */
internal class SqlDuplicateMerger(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val stats: SeriesStats = SeriesStats(database),
) : DuplicateMerger {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val entries = database.libraryEntryEntityQueries
    private val shelves = database.libraryEntryCategoryEntityQueries
    private val categories = database.libraryCategoryEntityQueries
    private val estimates = database.releaseEstimateEntityQueries
    private val links = database.libraryLinkedSourceEntityQueries
    private val merges = database.libraryMergeQueries

    override suspend fun candidates(installedSourceIds: Set<String>): Outcome<List<DuplicateCandidate>> =
        access.outcome("reading the titles to compare") {
            merges.selectCandidates().executeAsList().map { row ->
                val local = row.sourceId == LOCAL_SOURCE
                DuplicateCandidate(
                    series = SeriesRef(row.sourceId, row.mangaId),
                    sourceLabel = row.sourceLabel,
                    title = row.title,
                    novel =
                        when (StoredNames.mediumOf(row.medium)) {
                            SourceMedium.Novel -> true
                            SourceMedium.Comics -> false
                            SourceMedium.Both, SourceMedium.Video, null -> null
                        },
                    local = local,
                    addedAtEpochMillis = row.addedAtEpochMillis,
                    pinned = row.pinned != 0L,
                    weight =
                        TitleWeight(
                            reads = row.readCount.toInt(),
                            history = row.historyRows.toInt(),
                            tracked = row.tracked != 0L,
                            installed = local || row.sourceId in installedSourceIds,
                        ),
                )
            }
        }

    override suspend fun merge(requests: List<DuplicateMergeRequest>): Outcome<MergeReceipt> =
        access.outcome("merging duplicate titles") {
            val now = clock.now().toEpochMilliseconds()
            val done = ArrayList<MergedGroup>()
            for (request in requests) {
                val keeper = load(request.keeper) ?: continue
                val losers =
                    request.losers
                        .distinct()
                        .filter { it != request.keeper }
                        .mapNotNull(::load)
                if (losers.isNotEmpty()) done += mergeGroup(keeper, losers, now)
            }
            if (done.isEmpty()) return@outcome MergeReceipt.None
            merges.upsertLedger(now, MergeSnapshot(done).encode())
            MergeReceipt(groups = done.size, titles = done.sumOf { it.losers.size }, shelves = done.sumOf { it.gainedShelves.size })
        }

    override suspend fun lastMerge(): Outcome<MergeSummary?> =
        access.outcome("reading the last merge") {
            val row = merges.selectLedger().executeAsOneOrNull() ?: return@outcome null
            val snapshot = MergeSnapshot.decode(row.snapshotJson) ?: return@outcome null
            MergeSummary(snapshot.groups.size, snapshot.groups.sumOf { it.losers.size }, row.mergedAtEpochMillis)
        }

    override suspend fun undo(): Outcome<Int> =
        access.outcome("putting a merge back") {
            val row = merges.selectLedger().executeAsOneOrNull() ?: return@outcome 0
            val snapshot = MergeSnapshot.decode(row.snapshotJson)
            if (snapshot == null) {
                errorLog.record("The merge ledger could not be read, so it was cleared.", LogLevel.Warning)
                merges.deleteLedger()
                return@outcome 0
            }
            var restored = 0
            for (group in snapshot.groups) restored += unmergeGroup(group)
            merges.deleteLedger()
            restored
        }

    private fun load(series: SeriesRef): LibraryEntry? =
        entries.selectByKey(series.sourceId, series.mangaId).executeAsOneOrNull()?.toEntry(shelfIds(series))

    private fun shelfIds(series: SeriesRef): Set<String> =
        shelves.selectCategoryIdsFor(series.sourceId, series.mangaId).executeAsList().toSet()

    private fun mergeGroup(
        keeper: LibraryEntry,
        losers: List<LibraryEntry>,
        now: Long,
    ): MergedGroup {
        val owner = keeper.series
        val held = keeper.categoryIds.toMutableSet()
        val gained = ArrayList<String>()
        val added = ArrayList<StoredLink>()
        val titles = ArrayList<MergedTitle>()
        var pinned = keeper.pinned
        var addedAt = keeper.addedAtEpochMillis
        var score = keeper.trackerScore
        var adopted: Double? = null

        fun link(
            copy: SeriesRef,
            label: String,
        ) {
            if (copy == owner || links.isLinked(owner.sourceId, owner.mangaId, copy.sourceId, copy.mangaId).executeAsOne() > 0L) return
            val position = links.countForOwner(owner.sourceId, owner.mangaId).executeAsOne()
            links.insertLink(owner.sourceId, owner.mangaId, copy.sourceId, copy.mangaId, label, position)
            added += StoredLink(copy.sourceId, copy.mangaId, label, position)
        }
        for (loser in losers) {
            val memberships = shelves.selectMembershipsFor(loser.series.sourceId, loser.series.mangaId).executeAsList()
            val own = links.selectForOwner(loser.series.sourceId, loser.series.mangaId).executeAsList()
            titles +=
                MergedTitle(
                    entry = StoredEntry.of(loser),
                    shelves = memberships.map { StoredShelf(it.categoryId, it.position) },
                    links = own.map { StoredLink(it.linkedSourceId, it.linkedMangaId, it.linkedLabel, it.position) },
                    estimate =
                        estimates.selectForSeries(loser.series.sourceId, loser.series.mangaId).executeAsOneOrNull()?.let {
                            StoredEstimate(
                                it.intervalMs,
                                it.nextExpectedAtEpochMillis,
                                it.sampleSize,
                                it.confidence,
                                it.deviationMs,
                                it.habitualWeekday,
                            )
                        },
                )
            for (membership in memberships) {
                if (held.add(membership.categoryId)) gained += membership.categoryId
            }
            pinned = pinned || loser.pinned
            addedAt = minOf(addedAt, loser.addedAtEpochMillis)
            if (score == null && loser.trackerScore != null) {
                score = loser.trackerScore
                adopted = score
            }
            // Two copies on one site would read as the same pill twice.
            val sameSite = loser.series.sourceId == owner.sourceId
            link(loser.series, if (sameSite) "${loser.sourceLabel} (other copy)" else loser.sourceLabel)
            for (copy in own) link(SeriesRef(copy.linkedSourceId, copy.linkedMangaId), copy.linkedLabel)
        }
        for (id in gained) shelves.insertMembership(id, owner.sourceId, owner.mangaId, null)
        if (pinned && !keeper.pinned) entries.setPinned(1L, owner.sourceId, owner.mangaId)
        if (adopted != null) entries.setTrackerScore(adopted, owner.sourceId, owner.mangaId)
        if (addedAt < keeper.addedAtEpochMillis) {
            merges.setAddedAt(addedAt, now, owner.sourceId, owner.mangaId)
        } else {
            entries.touch(now, owner.sourceId, owner.mangaId)
        }
        // No removal is recorded: the cloud row of a merged title stays, and a pull skips it because it is a linked copy.
        for (loser in losers) {
            val gone = loser.series
            links.deleteForOwner(gone.sourceId, gone.mangaId)
            shelves.deleteForTitle(gone.sourceId, gone.mangaId)
            estimates.delete(gone.sourceId, gone.mangaId)
            entries.deleteByKey(gone.sourceId, gone.mangaId)
        }
        return MergedGroup(StoredEntry.of(keeper), titles, added, gained, adopted)
    }

    private fun unmergeGroup(group: MergedGroup): Int {
        var restored = 0
        for (title in group.losers) {
            val entry = title.entry.toEntry()
            val series = entry.series
            // A title that has a card of its own is nobody's copy.
            merges.deleteLinksToCopy(series.sourceId, series.mangaId)
            if (entries.isSaved(series.sourceId, series.mangaId).executeAsOne() > 0L) continue
            entries.insertRestored(entry, stats.compute(series, entry.knownTotal()))
            for (shelf in title.shelves) {
                if (categories.selectById(shelf.categoryId).executeAsOneOrNull() == null) continue
                shelves.insertMembership(shelf.categoryId, series.sourceId, series.mangaId, shelf.position)
            }
            for (link in title.links) {
                links.insertLink(series.sourceId, series.mangaId, link.sourceId, link.mangaId, link.label, link.position)
            }
            title.estimate?.let {
                estimates.upsert(
                    series.sourceId,
                    series.mangaId,
                    it.intervalMs,
                    it.nextExpectedAt,
                    it.sampleSize,
                    it.confidence,
                    it.deviationMs,
                    it.habitualWeekday,
                )
            }
            restored++
        }
        val before = group.keeper.toEntry()
        val owner = before.series
        if (entries.isSaved(owner.sourceId, owner.mangaId).executeAsOne() == 0L) return restored
        for (link in group.addedLinks) links.deleteLink(owner.sourceId, owner.mangaId, link.sourceId, link.mangaId)
        for (id in group.gainedShelves) shelves.deleteMembership(id, owner.sourceId, owner.mangaId)
        val pinnedNow = entries.selectPinned(owner.sourceId, owner.mangaId).executeAsOneOrNull() == 1L
        val pinned = before.pinned || (pinnedNow && group.losers.none { it.entry.pinned })
        entries.setPinned(if (pinned) 1L else 0L, owner.sourceId, owner.mangaId)
        val adopted = group.adoptedScore
        if (adopted != null && entries.selectTrackerScore(owner.sourceId, owner.mangaId).executeAsOneOrNull() == adopted) {
            entries.setTrackerScore(NO_SCORE, owner.sourceId, owner.mangaId)
        }
        merges.restoreAddedAt(before.addedAtEpochMillis, owner.sourceId, owner.mangaId)
        return restored
    }
}
