package moe.boundless.data.library.entries

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.migration.MigrationCarry
import moe.boundless.core.model.migration.MigrationMatching
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.OldTitleData
import moe.boundless.core.model.migration.TitleCarryResult
import moe.boundless.core.model.migration.TitleMove
import moe.boundless.data.library.LibraryMigration
import moe.boundless.data.library.history.insertRecord
import moe.boundless.data.library.history.toRecord
import moe.boundless.data.library.sql.SeriesStats
import kotlin.time.Clock

/** [LibraryMigration] over the library, read mark, history and tracking link tables. Each call is one transaction. */
internal class SqlLibraryMigration(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    private val clock: Clock,
    private val stats: SeriesStats = SeriesStats(database),
) : LibraryMigration {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val entries = database.libraryEntryEntityQueries
    private val shelves = database.libraryEntryCategoryEntityQueries
    private val estimates = database.releaseEstimateEntityQueries
    private val tombstones = database.libraryTombstoneEntityQueries
    private val marks = database.readChapterEntityQueries
    private val history = database.readingHistoryEntityQueries
    private val imported = database.importedChapterNumberEntityQueries
    private val links = database.trackingLinkEntityQueries
    private val sourceLinks = database.libraryLinkedSourceEntityQueries

    override suspend fun gather(
        series: SeriesRef,
        oldChapters: List<SourceChapter>,
    ): Outcome<OldTitleData> =
        access.outcome("reading what a title holds before it moves") {
            val readIds = marks.selectIdsForSeries(series.sourceId, series.mangaId).executeAsList().toHashSet()
            val rows = history.selectForSeries(series.sourceId, series.mangaId).executeAsList().map { it.toRecord() }
            val furthest = history.selectFurthestForSeries(series.sourceId, series.mangaId).executeAsOneOrNull()?.toRecord()
            var furthestNumber = furthest?.chapterNumber
            if (furthest != null && MigrationMatching.chapterNumberKey(furthestNumber) == null) {
                for (chapter in oldChapters) if (chapter.id == furthest.chapterId) furthestNumber = chapter.number
            }
            OldTitleData(
                readKeys =
                    MigrationCarry.readNumberKeys(
                        oldChapters = oldChapters,
                        history = rows,
                        isRead = { it in readIds },
                        importedKeys =
                            imported
                                .selectForSeries(series.sourceId, series.mangaId)
                                .executeAsList()
                                .map { it.toInt() }
                                .toSet(),
                    ),
                readCount = readIds.size,
                history = furthest,
                historyNumber = furthestNumber,
                newestHistoryAtEpochMillis = rows.firstOrNull()?.timestampEpochMillis,
                trackerLinks =
                    links.selectForSeries(series.sourceId, series.mangaId).executeAsList().map {
                        TrackingLink(series, it.tracker, it.trackerMediaId)
                    },
            )
        }

    override suspend fun move(move: TitleMove): Outcome<Boolean> =
        access.outcome("moving a title to another source") {
            val old = entries.selectByKey(move.old.sourceId, move.old.mangaId).executeAsOneOrNull() ?: return@outcome false
            val target = move.target
            val targetSaved = entries.isSaved(target.sourceId, target.mangaId).executeAsOne() > 0L
            if (!targetSaved) {
                val memberships = shelves.selectMembershipsFor(move.old.sourceId, move.old.mangaId).executeAsList()
                val now = clock.now().toEpochMilliseconds()
                val fresh =
                    NewLibraryEntry(
                        series = target,
                        sourceLabel = move.targetLabel,
                        title = move.title,
                        subtitle = old.subtitle,
                        coverUrl = move.coverUrl ?: old.coverUrl,
                        imageHeaders = if (move.coverUrl != null) move.imageHeaders else EntryJson.decodeHeaders(old.imageHeadersJson),
                        genres = move.genres,
                        contentRating = move.contentRating,
                        status = move.status,
                        medium = move.medium,
                        knownChapterCount = move.knownChapterCount,
                        categoryIds = emptySet(),
                    )
                entries.insertNew(fresh, stats.compute(target, move.knownChapterCount), now)
                // What belongs to the reader and not to a listing moves with the title.
                entries.carryOver(
                    pinned = old.pinned,
                    trackerScore = old.trackerScore,
                    latestChapterAtEpochMillis = old.latestChapterAtEpochMillis,
                    newChapterCount = old.newChapterCount,
                    addedAtEpochMillis = old.addedAtEpochMillis,
                    trackerStatus = old.trackerStatus,
                    trackerStatusAtEpochMillis = old.trackerStatusAtEpochMillis,
                    sourceId = target.sourceId,
                    mangaId = target.mangaId,
                )
                for (membership in memberships) {
                    shelves.insertMembership(
                        membership.categoryId,
                        target.sourceId,
                        target.mangaId,
                        membership.position,
                    )
                }
                sourceLinks.copyToOwner(target.sourceId, target.mangaId, move.old.sourceId, move.old.mangaId)
            }
            sourceLinks.deleteForOwner(move.old.sourceId, move.old.mangaId)
            shelves.deleteForTitle(move.old.sourceId, move.old.mangaId)
            estimates.delete(move.old.sourceId, move.old.mangaId)
            entries.deleteByKey(move.old.sourceId, move.old.mangaId)
            tombstones.upsert(move.old.sourceId, move.old.mangaId, clock.now().toEpochMilliseconds())
            true
        }

    override suspend fun carry(
        move: TitleMove,
        data: OldTitleData,
        newChapters: List<SourceChapter>?,
        options: MigrationOptions,
    ): Outcome<TitleCarryResult> =
        access.outcome("carrying a title's reading data over") {
            val target = move.target
            var marked = 0
            var historyCarried = false
            var progressSkipped = false
            val wantsProgress = options.carryReadProgress && data.readKeys.isNotEmpty()
            val wantsHistory = options.carryHistory && data.history != null
            if (wantsProgress || wantsHistory) {
                if (newChapters == null) {
                    progressSkipped = true
                } else {
                    if (wantsProgress) {
                        val ids = MigrationCarry.chaptersForNumberKeys(data.readKeys, newChapters).map { it.id }
                        if (ids.isEmpty()) {
                            progressSkipped = true
                        } else {
                            // A mark from another source is backfill: read at time zero, so it never counts as reading activity.
                            for (id in ids) {
                                if (marks.isRead(target.sourceId, target.mangaId, id).executeAsOne() == 0L) {
                                    marks.insertRead(target.sourceId, target.mangaId, id, 0L)
                                    marked++
                                }
                            }
                        }
                    }
                    if (wantsHistory) {
                        val source = checkNotNull(data.history)
                        val carried =
                            MigrationCarry.carriedHistory(
                                source = source,
                                oldChapterNumber = data.historyNumber,
                                timestampEpochMillis = data.newestHistoryAtEpochMillis ?: source.timestampEpochMillis,
                                newChapters = newChapters,
                                target = target,
                                targetLabel = move.targetLabel,
                                title = move.title,
                                coverUrl = move.coverUrl,
                            )
                        when {
                            carried == null -> {
                                if (!wantsProgress) progressSkipped = true
                            }

                            history.selectOne(target.sourceId, target.mangaId, carried.chapterId).executeAsOneOrNull() != null -> {}

                            else -> {
                                history.insertRecord(carried)
                                historyCarried = true
                            }
                        }
                    }
                    stats.refresh(target)
                }
            }
            var linked = 0
            if (options.carryTrackerLinks) {
                val now = clock.now().toEpochMilliseconds()
                for (link in data.trackerLinks) {
                    if (links.isLinked(target.sourceId, target.mangaId, link.tracker).executeAsOne() > 0L) continue
                    links.insertLink(target.sourceId, target.mangaId, link.tracker, link.trackerMediaId, now)
                    linked++
                }
            }
            TitleCarryResult(
                chaptersMarkedRead = marked,
                historyCarried = historyCarried,
                trackerLinksCarried = linked,
                progressSkipped = progressSkipped,
            )
        }
}
