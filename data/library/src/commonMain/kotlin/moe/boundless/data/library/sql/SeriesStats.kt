package moe.boundless.data.library.sql

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryStats

/**
 * Keeps the maintained columns of a saved title (read count, unread count, last read time, progress) equal to what they are
 * computed from: its read marks, its history and its chapter total. Every writer of one of those facts calls [refresh] in the
 * same transaction, so a list never counts read marks and never disagrees with them (design section 7.1).
 *
 * A title that is not saved has no row to keep, so [refresh] does nothing for it.
 */
internal class SeriesStats(
    database: BoundlessDatabase,
) {
    private val entries = database.libraryEntryEntityQueries
    private val marks = database.readChapterEntityQueries
    private val history = database.readingHistoryEntityQueries

    /** Recomputes the columns of [series]. Call inside the transaction that changed their inputs. */
    fun refresh(series: SeriesRef) {
        val saved = entries.selectChapterCounts(series.sourceId, series.mangaId).executeAsOneOrNull() ?: return
        val values = compute(series, saved.knownChapterCount.toKnownTotal())
        entries.updateReadStats(
            readCount = values.readCount.toLong(),
            unreadCount = values.unreadCount.toLong(),
            lastReadAtEpochMillis = values.lastReadAtEpochMillis,
            progressPermille = values.progressPermille?.toLong(),
            sourceId = series.sourceId,
            mangaId = series.mangaId,
        )
    }

    /** The values for a title with the chapter total [known], without writing them. Used by [refresh] and by a title being added. */
    fun compute(
        series: SeriesRef,
        known: Int?,
    ): Stats {
        val readCount = marks.countForSeries(series.sourceId, series.mangaId).executeAsOne().toInt()
        val newest = history.selectNewestForSeries(series.sourceId, series.mangaId).executeAsOneOrNull()
        // The open chapter adds its share only while it is not finished, so a chapter is never counted twice.
        val open =
            newest
                ?.takeIf { marks.isRead(series.sourceId, series.mangaId, it.chapterId).executeAsOne() == 0L }
                ?.progressFraction
        return Stats(
            readCount = readCount,
            unreadCount = LibraryStats.unreadCount(known, readCount),
            lastReadAtEpochMillis = newest?.timestampEpochMillis ?: 0L,
            progressPermille = LibraryStats.progressPermille(known, readCount, open),
        )
    }

    /** The maintained columns of one title. */
    class Stats(
        val readCount: Int,
        val unreadCount: Int,
        val lastReadAtEpochMillis: Long,
        val progressPermille: Int?,
    )
}

/** The stored chapter total as the domain reads it: -1 is "no source has reported one yet". */
internal fun Long.toKnownTotal(): Int? = if (this < 0L) null else toInt()

/** The domain's chapter total as stored. */
internal fun Int?.toStoredTotal(): Long = this?.toLong() ?: -1L
