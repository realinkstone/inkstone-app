package moe.boundless.data.library.backup.library

import moe.boundless.core.database.sql.LibraryEntryEntityQueries
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.StoredNames
import moe.boundless.data.library.entries.EntryJson
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.library.sql.toStoredTotal

/**
 * Inserts a title exactly as the file says (backup design 6.3): the times, the pin, the score and the counts are the file's,
 * the maintained columns are the [stats] computed from what is here, and a sentinel the file could not mean (a negative total
 * or score, a time before the epoch) is stored as the sentinel for none, so the sort indexes never see a value they cannot order.
 */
internal fun LibraryEntryEntityQueries.insertRestored(
    entry: LibraryEntry,
    stats: SeriesStats.Stats,
) {
    insertEntry(
        sourceId = entry.series.sourceId,
        mangaId = entry.series.mangaId,
        sourceLabel = entry.sourceLabel,
        title = entry.title,
        titleKey = entry.title.lowercase(),
        subtitle = entry.subtitle,
        coverUrl = entry.coverUrl,
        imageHeadersJson = EntryJson.encodeHeaders(entry.imageHeaders),
        genresJson = EntryJson.encodeGenres(entry.genres),
        contentRating = StoredNames.of(entry.contentRating),
        status = entry.status,
        medium = StoredNames.of(entry.medium),
        knownChapterCount = entry.knownTotal().toStoredTotal(),
        newChapterCount = entry.newChapterCount.coerceAtLeast(0).toLong(),
        pinned = if (entry.pinned) 1L else 0L,
        trackerScore = entry.trackerScore?.takeIf { it >= 0.0 }?.takeIf { it.isFinite() } ?: NO_SCORE,
        latestChapterAtEpochMillis = (entry.latestChapterAtEpochMillis ?: 0L).coerceAtLeast(0L),
        addedAtEpochMillis = entry.addedAtEpochMillis,
        updatedAtEpochMillis = entry.updatedAtEpochMillis,
        readCount = stats.readCount.toLong(),
        unreadCount = stats.unreadCount.toLong(),
        lastReadAtEpochMillis = stats.lastReadAtEpochMillis,
        progressPermille = stats.progressPermille?.toLong(),
        lastCheckedAtEpochMillis = (entry.lastCheckedAtEpochMillis ?: 0L).coerceAtLeast(0L),
    )
}

/** The chapter total the file reports, or null for none and for a negative number. */
internal fun LibraryEntry.knownTotal(): Int? = knownChapterCount?.takeIf { it >= 0 }

private const val NO_SCORE: Double = -1.0
