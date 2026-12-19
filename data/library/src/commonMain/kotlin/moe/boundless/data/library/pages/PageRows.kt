package moe.boundless.data.library.pages

import app.cash.sqldelight.db.SqlCursor
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.StoredNames
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.entries.EntryJson
import moe.boundless.data.library.sql.toKnownTotal

/**
 * Maps the cursor of a page statement to rows. A full row is the columns of [LibraryPageSql.ROW_COLUMNS] in that order, with
 * the three sentinels of design 7.1 turned back into null (a total of -1, a score of -1) and the rating and the medium read
 * from their stored text. A light row carries only what an ordering made in memory reads, and is never shown.
 */
internal object PageRows {
    private const val SOURCE_ID = 0
    private const val MANGA_ID = 1
    private const val SOURCE_LABEL = 2
    private const val TITLE = 3
    private const val TITLE_KEY = 4
    private const val COVER_URL = 5
    private const val HEADERS = 6
    private const val RATING = 7
    private const val STATUS = 8
    private const val MEDIUM = 9
    private const val KNOWN = 10
    private const val NEW = 11
    private const val READ = 12
    private const val UNREAD = 13
    private const val PROGRESS = 14
    private const val PINNED = 15
    private const val SCORE = 16
    private const val LATEST = 17
    private const val ADDED = 18
    private const val LAST_READ = 19
    private const val GENRES = 20
    private const val TRACKER_STATUS = 21
    private const val TRACKER_STATUS_AT = 22

    /** The full row the cursor stands on. */
    fun read(cursor: SqlCursor): LibraryRow =
        LibraryRow(
            series = SeriesRef(cursor.text(SOURCE_ID), cursor.text(MANGA_ID)),
            sourceLabel = cursor.text(SOURCE_LABEL),
            title = cursor.text(TITLE),
            titleKey = cursor.text(TITLE_KEY),
            coverUrl = cursor.getString(COVER_URL),
            coverHeaders = EntryJson.decodeHeaders(cursor.getString(HEADERS)),
            contentRating = StoredNames.ratingOf(cursor.getString(RATING)),
            status = cursor.getString(STATUS),
            medium = StoredNames.mediumOf(cursor.getString(MEDIUM)),
            knownChapterCount = cursor.number(KNOWN).toKnownTotal(),
            newChapterCount = cursor.number(NEW).toInt(),
            readCount = cursor.number(READ).toInt(),
            unreadCount = cursor.number(UNREAD).toInt(),
            progressPermille = cursor.getLong(PROGRESS)?.toInt(),
            pinned = cursor.number(PINNED) != 0L,
            trackerScore = cursor.getDouble(SCORE)?.takeIf { it >= 0.0 },
            latestChapterAtEpochMillis = cursor.number(LATEST),
            addedAtEpochMillis = cursor.number(ADDED),
            lastReadAtEpochMillis = cursor.number(LAST_READ),
            genres = EntryJson.decodeGenres(cursor.text(GENRES)),
            trackerStatus = trackerStatusOf(cursor.getString(TRACKER_STATUS)),
            trackerStatusAtEpochMillis = cursor.getLong(TRACKER_STATUS_AT),
        )

    /** A stored tracker status by its name; anything else, and none, is unknown. */
    private fun trackerStatusOf(name: String?): MangaStatus = MangaStatus.entries.firstOrNull { it.name == name } ?: MangaStatus.Unknown

    /**
     * The light row of [LibraryPageSql.light] for [order]: the fifth column is the sort column of an indexed order (set on the
     * field [LibraryOrdering][moe.boundless.core.model.library.LibraryOrdering] sorts by), the reading progress, or the shelf
     * position, which [placed] collects for a shelf's own order.
     */
    fun readLight(
        cursor: SqlCursor,
        order: LibraryOrder,
        placed: MutableMap<String, Int>,
    ): LibraryRow {
        val series = SeriesRef(cursor.text(0), cursor.text(1))
        var added = 0L
        var lastRead = 0L
        var latest = 0L
        var unread = 0
        var fresh = 0
        var known: Int? = null
        var score: Double? = null
        var progress: Int? = null
        if (order is LibraryOrder.By) {
            val value = cursor.getDouble(EXTRA) ?: 0.0
            when (SortIndex.of(order.key)) {
                SortIndex.Title -> Unit
                SortIndex.Added -> added = value.toLong()
                SortIndex.LastRead -> lastRead = value.toLong()
                SortIndex.Updated -> latest = value.toLong()
                SortIndex.Unread -> unread = value.toInt()
                SortIndex.New -> fresh = value.toInt()
                SortIndex.Chapters -> known = value.toLong().toKnownTotal()
                SortIndex.Score -> score = value.takeIf { it >= 0.0 }
            }
        } else if (order is LibraryOrder.Progress) {
            progress = cursor.getLong(EXTRA)?.toInt()
        } else if (order is LibraryOrder.Custom) {
            cursor.getLong(EXTRA)?.let { placed[libraryKey(series)] = it.toInt() }
        }
        return LibraryRow(
            series = series,
            sourceLabel = "",
            title = "",
            titleKey = cursor.text(2),
            coverUrl = null,
            coverHeaders = null,
            contentRating = null,
            status = null,
            medium = null,
            knownChapterCount = known,
            newChapterCount = fresh,
            readCount = 0,
            unreadCount = unread,
            progressPermille = progress,
            pinned = cursor.number(3) != 0L,
            trackerScore = score,
            latestChapterAtEpochMillis = latest,
            addedAtEpochMillis = added,
            lastReadAtEpochMillis = lastRead,
        )
    }

    private const val EXTRA = 4

    // A NOT NULL column is never null, so an empty text or a zero here cannot be a stored value being hidden.
    private fun SqlCursor.text(index: Int): String = getString(index).orEmpty()

    private fun SqlCursor.number(index: Int): Long = getLong(index) ?: 0L
}
