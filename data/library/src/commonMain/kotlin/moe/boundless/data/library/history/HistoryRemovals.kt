package moe.boundless.data.library.history

import migrations.ReadingHistoryEntity
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.data.library.entries.StoreAccess
import kotlin.time.Clock

/**
 * Removing history and putting it back. Each call is one transaction that deletes the rows, moves their reading time into the
 * bank, refreshes the titles it touched and returns what it took out, newest first, so Undo can give it back. A call that finds
 * nothing writes nothing.
 */
internal class HistoryRemovals(
    private val access: StoreAccess,
    private val table: HistoryTable,
    private val clock: Clock,
) {
    suspend fun remove(record: HistoryRecord): Outcome<HistoryRemoval> =
        access.outcome("removing a chapter from history") {
            val series = record.series
            // The stored row is what Undo must give back, not the copy a screen held, which may be older.
            val row = table.rows.selectOne(series.sourceId, series.mangaId, record.chapterId).executeAsOneOrNull() ?: return@outcome NOTHING
            table.rows.deleteOne(series.sourceId, series.mangaId, record.chapterId)
            removed(listOf(row))
        }

    suspend fun removeTitle(series: SeriesRef): Outcome<HistoryRemoval> =
        access.outcome("removing a title from history") {
            val rows = table.rows.selectForSeries(series.sourceId, series.mangaId).executeAsList()
            if (rows.isEmpty()) return@outcome NOTHING
            table.rows.deleteForSeries(series.sourceId, series.mangaId)
            removed(rows)
        }

    suspend fun clear(
        range: HistoryClearRange,
        nowEpochMillis: Long,
        startOfTodayEpochMillis: Long,
    ): Outcome<HistoryRemoval> =
        access.outcome("clearing history") {
            when (range) {
                HistoryClearRange.Last2Hours -> since(nowEpochMillis - TWO_HOURS_MS)
                HistoryClearRange.Today -> since(startOfTodayEpochMillis)
                HistoryClearRange.NotInLibrary -> notInLibrary()
                HistoryClearRange.Everything -> everything()
            }
        }

    /**
     * Puts back what [removal] took out. A chapter that has a row now was read again since, and its new row wins. The bank gives
     * back the time of the rows that return and keeps the time of the others, so the total neither drops nor counts a chapter twice.
     */
    suspend fun restore(removal: HistoryRemoval): Outcome<Int> {
        if (removal.isEmpty) return Outcome.Success(0)
        val now = clock.now().toEpochMilliseconds()
        return access.outcome("restoring history") {
            val back =
                removal.records
                    .distinctBy { it.series to it.chapterId }
                    .filter { table.rows.selectOne(it.series.sourceId, it.series.mangaId, it.chapterId).executeAsOneOrNull() == null }
            // Stamped as touched now: the removal queued a tombstone for sync, and an old stamp would lose to it.
            for (record in back) table.rows.insertRecord(record.copy(updatedAtEpochMillis = now))
            moveBank(takeBack = minOf(back.sumOf { it.timeReadMs }, removal.bankedTimeMs), giveBack = removal.zeroedBankMs)
            val trimmed = table.trim()
            table.refresh(trimmed + back.map { it.series })
            back.size
        }
    }

    private fun since(cutoff: Long): HistoryRemoval {
        val rows = table.rows.selectSince(cutoff).executeAsList()
        if (rows.isEmpty()) return NOTHING
        table.rows.deleteSince(cutoff)
        return removed(rows)
    }

    private fun notInLibrary(): HistoryRemoval {
        val rows = table.rows.selectNotInLibrary().executeAsList()
        if (rows.isEmpty()) return NOTHING
        table.rows.deleteNotInLibrary()
        return removed(rows)
    }

    // Everything drops the reading time of the bank too, which is the one removal that does not bank, so Undo is told what to give back.
    private fun everything(): HistoryRemoval {
        val rows = table.rows.selectAllRecent().executeAsList()
        val zeroed = table.bank.selectBank().executeAsOne()
        if (rows.isEmpty() && zeroed == 0L) return NOTHING
        table.rows.deleteAll()
        if (zeroed != 0L) table.bank.setBank(0L)
        table.moments.deleteAll()
        table.refresh(rows.mapTo(HashSet()) { it.series() })
        return HistoryRemoval(rows.map { it.toRecord() }, bankedTimeMs = 0L, zeroedBankMs = zeroed)
    }

    /** The bookkeeping of a removal whose [rows] are already deleted: their time into the bank and a refresh of their titles. */
    private fun removed(rows: List<ReadingHistoryEntity>): HistoryRemoval {
        val banked = rows.sumOf { it.timeReadMs }
        if (banked > 0L) table.bank.addToBank(banked)
        table.refresh(rows.mapTo(HashSet()) { it.series() })
        return HistoryRemoval(rows.map { it.toRecord() }, bankedTimeMs = banked)
    }

    private fun moveBank(
        takeBack: Long,
        giveBack: Long,
    ) {
        if (takeBack == 0L && giveBack == 0L) return
        val current = table.bank.selectBank().executeAsOne()
        val next = maxOf(0L, current - takeBack) + giveBack
        if (next != current) table.bank.setBank(next)
    }

    private companion object {
        const val TWO_HOURS_MS: Long = 2L * 60L * 60L * 1000L
        val NOTHING = HistoryRemoval(records = emptyList(), bankedTimeMs = 0L)
    }
}
