package moe.boundless.data.library.history

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.sql.SeriesStats

/**
 * What the writers of the history table share: the queries, the cap and the refresh of the maintained columns. Every method
 * runs inside the caller's transaction, so a write and the refresh it needs are one commit.
 */
internal class HistoryTable(
    database: BoundlessDatabase,
    private val stats: SeriesStats,
    private val cap: Long,
) {
    val rows = database.readingHistoryEntityQueries
    val bank = database.historyBankEntityQueries
    val moments = database.readingMomentEntityQueries

    /**
     * Moves the rows beyond the cap into the bank, oldest first, so the total of the statistics never drops when a row ages out.
     * Returns the titles those rows belonged to, whose last read time and progress then need a refresh.
     */
    fun trim(): Set<SeriesRef> {
        if (rows.countAll().executeAsOne() <= cap) return emptySet()
        val beyond = rows.selectOldestBeyond(cap).executeAsList()
        val banked = beyond.sumOf { it.timeReadMs }
        if (banked > 0L) bank.addToBank(banked)
        for (row in beyond) rows.deleteOne(row.sourceId, row.mangaId, row.chapterId)
        return beyond.mapTo(HashSet()) { it.series() }
    }

    /** Recomputes the last read time and the progress of each saved title in [series]. A title that is not saved has no row to keep. */
    fun refresh(series: Iterable<SeriesRef>) {
        for (one in series) stats.refresh(one)
    }
}
