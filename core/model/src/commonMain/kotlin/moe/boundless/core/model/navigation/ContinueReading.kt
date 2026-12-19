package moe.boundless.core.model.navigation

import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow

/**
 * The titles the floating Continue Reading button and the Mac sidebar offer (the Flutter `continueReadingTarget`,
 * `continueReadingEntries` and `updatedLibraryItems`). Pure: the caller hands in History newest first and decides what the
 * content rules [hidden] hide, so a long History is read only as far as the answer needs.
 */
public object ContinueReading {
    /** How many rows each of the Mac sidebar's two sections lists at most. */
    public const val SIDEBAR_SECTION_LIMIT: Int = 5

    /**
     * The row the Continue button opens: the newest in [records] that nothing hides. Null while incognito is on, outside
     * Parental Controls reading hours ([withinReadingHours] false), or when every record is hidden.
     */
    public fun target(
        records: List<HistoryRecord>,
        incognito: Boolean,
        withinReadingHours: Boolean = true,
        hidden: (HistoryRecord) -> Boolean,
    ): HistoryRecord? {
        if (incognito || !withinReadingHours) return null
        return records.firstOrNull { !hidden(it) }
    }

    /**
     * What Continue Reading lists: nothing while incognito or outside reading hours, else the newest record of each title that
     * nothing hides, at most [limit]. A title read through several chapters takes one row, so another chapter of it moves that
     * row up instead of adding one beside it.
     */
    public fun entries(
        records: List<HistoryRecord>,
        incognito: Boolean,
        withinReadingHours: Boolean = true,
        limit: Int = SIDEBAR_SECTION_LIMIT,
        hidden: (HistoryRecord) -> Boolean,
    ): List<HistoryRecord> {
        if (incognito || !withinReadingHours || limit <= 0) return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<HistoryRecord>(limit)
        for (record in records) {
            if (hidden(record)) continue
            if (!seen.add(record.series.sourceId + "|" + record.series.mangaId)) continue
            result.add(record)
            if (result.size == limit) break
        }
        return result
    }

    /**
     * The titles of [visible] with new chapters, the most new chapters first (ties stay in the order given), at most [limit].
     * Pass only what the Library shows, so a title the content rules hide stays out of the sidebar.
     */
    public fun updatedTitles(
        visible: List<LibraryRow>,
        limit: Int = SIDEBAR_SECTION_LIMIT,
    ): List<LibraryRow> = visible.filter { it.newChapterCount > 0 }.sortedByDescending { it.newChapterCount }.take(limit.coerceAtLeast(0))
}
