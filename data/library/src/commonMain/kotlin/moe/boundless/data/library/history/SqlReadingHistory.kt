package moe.boundless.data.library.history

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.core.model.library.ReadingAnchor
import moe.boundless.core.model.library.ReadingPosition
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.data.library.HistoryHead
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.library.ReadingRecorder
import moe.boundless.data.library.RecordResult
import moe.boundless.data.library.entries.StoreAccess
import moe.boundless.data.library.sql.SeriesStats
import kotlin.time.Clock

/**
 * [ReadingHistory] and [ReadingRecorder] over `readingHistoryEntity` and `historyBankEntity`: one object behind both contracts,
 * because the two sides share the rows (design sections 5.3 and 10). A write is one transaction that also refreshes the
 * maintained columns of the titles it touches. A read that cannot return an outcome gives null, an empty list or zero when the
 * database refuses, and the detail goes to the error log.
 */
internal class SqlReadingHistory(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    clock: Clock,
    incognito: IncognitoSession,
    cap: Long = MAX_HISTORY_ROWS,
    stats: SeriesStats = SeriesStats(database),
) : ReadingHistory,
    ReadingRecorder {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val table = HistoryTable(database, stats, cap)
    private val recorder = SqlReadingRecorder(access, table, incognito, clock)
    private val removals = HistoryRemovals(access, table, clock)

    // The table is capped, so one query reads all of it. The mapping runs on the io dispatcher too, off the collector's thread.
    override val records: Flow<List<HistoryRecord>> =
        access.guarded(
            what = "watching the history",
            fallback = emptyList(),
            source =
                table.rows
                    .selectAllRecent()
                    .asFlow()
                    .mapToList(access.io)
                    .map { rows -> rows.map { it.toRecord() } }
                    .flowOn(access.io),
        )

    // One row and a count, where `records` maps all 3000 rows again on every page turn.
    override val head: Flow<HistoryHead> =
        access.guarded(
            what = "watching the newest history row",
            fallback = HistoryHead(null, 0),
            source =
                combine(
                    table.rows
                        .selectNewest()
                        .asFlow()
                        .mapToOneOrNull(access.io)
                        .map { it?.toRecord() },
                    table.rows
                        .countAll()
                        .asFlow()
                        .mapToOne(access.io),
                ) { newest, count -> HistoryHead(newest, count.toInt()) }.flowOn(access.io),
        )

    override fun observeSeries(series: SeriesRef): Flow<List<HistoryRecord>> =
        access.guarded(
            what = "watching the history of a title",
            fallback = emptyList(),
            source =
                table.rows
                    .selectForSeries(series.sourceId, series.mangaId)
                    .asFlow()
                    .mapToList(access.io)
                    .map { rows -> rows.map { it.toRecord() } }
                    .distinctUntilChanged()
                    .flowOn(access.io),
        )

    override val totalTimeReadMs: Flow<Long> =
        access.guarded(
            what = "adding up the reading time",
            fallback = 0L,
            source =
                combine(
                    table.rows
                        .sumTimeRead()
                        .asFlow()
                        .mapToOne(access.io),
                    table.bank
                        .selectBank()
                        .asFlow()
                        .mapToOne(access.io),
                ) { inRows, banked -> inRows + banked }.distinctUntilChanged(),
        )

    override val readingHours: Flow<Map<Long, Long>> =
        access.guarded(
            what = "watching the hours read",
            fallback = emptyMap(),
            source =
                table.moments
                    .selectAll()
                    .asFlow()
                    .mapToList(access.io)
                    .map { rows -> rows.associate { it.hour to it.readMs } }
                    .flowOn(access.io),
        )

    // Reading time ticks rewrite the row every few seconds without moving the anchor, so equal anchors are held back.
    override fun observeAnchor(series: SeriesRef): Flow<ReadingAnchor?> =
        access.guarded(
            what = "watching where a title was left",
            fallback = null,
            source =
                table.rows
                    .selectFurthestForSeries(series.sourceId, series.mangaId)
                    .asFlow()
                    .mapToOneOrNull(access.io)
                    .map { it?.toAnchor() }
                    .distinctUntilChanged(),
        )

    override suspend fun anchorFor(series: SeriesRef): ReadingAnchor? =
        access.read<ReadingAnchor?>("reading where a title was left", null) {
            table.rows
                .selectFurthestForSeries(series.sourceId, series.mangaId)
                .executeAsOneOrNull()
                ?.toAnchor()
        }

    override suspend fun recordsFor(series: SeriesRef): List<HistoryRecord> =
        access.read("reading the history of a title", emptyList()) {
            table.rows
                .selectForSeries(series.sourceId, series.mangaId)
                .executeAsList()
                .map { it.toRecord() }
        }

    override suspend fun positionOf(chapter: ChapterRef): ReadingPosition? =
        access.read<ReadingPosition?>("reading the place in a chapter", null) {
            table.rows
                .selectOne(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
                .executeAsOneOrNull()
                ?.let { ReadingPosition(it.progressFraction, it.timeReadMs) }
        }

    override suspend fun remove(record: HistoryRecord): Outcome<HistoryRemoval> = removals.remove(record)

    override suspend fun removeTitle(series: SeriesRef): Outcome<HistoryRemoval> = removals.removeTitle(series)

    override suspend fun clear(
        range: HistoryClearRange,
        nowEpochMillis: Long,
        startOfTodayEpochMillis: Long,
    ): Outcome<HistoryRemoval> = removals.clear(range, nowEpochMillis, startOfTodayEpochMillis)

    override suspend fun restore(removal: HistoryRemoval): Outcome<Int> = removals.restore(removal)

    override suspend fun record(session: ReadingSession): Outcome<RecordResult> = recorder.record(session)

    override suspend fun addReadingTime(
        chapter: ChapterRef,
        deltaMs: Long,
        sourceAlwaysIncognito: Boolean,
    ): Outcome<Long?> = recorder.addReadingTime(chapter, deltaMs, sourceAlwaysIncognito)
}
