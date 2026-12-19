package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef

/**
 * One chapter the reader opened (the Flutter `HistoryEntry`, with the same fields). [chapterLabel] is the chapter's display
 * label at the time. The title, source label and cover are copied here because a title that is not saved has nowhere else
 * to keep them.
 */
public data class HistoryRecord(
    val series: SeriesRef,
    val chapterId: String,
    val sourceLabel: String,
    val title: String,
    val chapterLabel: String,
    /** The chapter's place in the list when it was read. Never trusted to find the chapter again, see the resume resolver. */
    val chapterIndex: Int,
    val chapterNumber: Double?,
    /** How far into the chapter the reader got, 0 to 1. */
    val progressFraction: Double,
    val timeReadMs: Long,
    val isNovel: Boolean,
    /** When the chapter was read. A removal leaves it alone. */
    val timestampEpochMillis: Long,
    /** When the row was last touched at all, a removal included. The clock account sync compares. */
    val updatedAtEpochMillis: Long,
    val coverUrl: String?,
    /**
     * The rating of the title when the chapter was read, so History hides a mature title for a signed out reader as the Library
     * does. Not in the Flutter record: null for an imported row and for a reader that did not know it, and then only the
     * source's own floor judges the title.
     */
    val contentRating: ContentRating? = null,
)

/**
 * The history row a title's Continue button resumes from: the furthest chapter the reader has opened (highest number, the
 * newest of equals), not the one opened last.
 */
public data class ReadingAnchor(
    val chapterId: String,
    val chapterNumber: Double?,
    val chapterLabel: String,
    val chapterIndex: Int,
    val progressFraction: Double,
    val timestampEpochMillis: Long,
)

/** Where a reader stood in one chapter. */
public data class ReadingPosition(
    val progressFraction: Double,
    val timeReadMs: Long,
)

/** What a reader reports each time it records its place. Incognito is decided by the recorder, from [sourceAlwaysIncognito]. */
public data class ReadingSession(
    val series: SeriesRef,
    val chapterId: String,
    val sourceLabel: String,
    val title: String,
    val chapterLabel: String,
    val chapterIndex: Int,
    val chapterNumber: Double?,
    val progressFraction: Double,
    val isNovel: Boolean,
    val coverUrl: String?,
    /** The installed source's Always Incognito switch. */
    val sourceAlwaysIncognito: Boolean,
    /** The rating of the title being read, from the details the reader was opened with, or null when it has none. */
    val contentRating: ContentRating? = null,
    /** The page in view (1 based) and how many the chapter has, or null when the reader has not reported them. */
    val page: Int? = null,
    val pageCount: Int? = null,
)

/** What a removal took out of history, enough to put it back. */
public data class HistoryRemoval(
    /** The removed rows, newest first. */
    val records: List<HistoryRecord>,
    /** Reading time of the removed rows that moved into the bank. Zero when the removal dropped it instead. */
    val bankedTimeMs: Long,
    /** Banked time a clear of everything wiped, to give back on undo. */
    val zeroedBankMs: Long = 0L,
) {
    /** True when nothing was removed. */
    val isEmpty: Boolean get() = records.isEmpty() && zeroedBankMs == 0L
}

/** The ranges the Clear History sheet offers. */
public enum class HistoryClearRange {
    Last2Hours,
    Today,
    NotInLibrary,
    Everything,
}

/** How the History tab orders its titles. */
public enum class HistorySortOrder {
    LastRead,
    OldestRead,
    TitleAscending,
    TitleDescending,
    Progress,
}

/** The History tab's Library facet. */
public enum class HistoryLibraryScope {
    Any,
    InLibrary,
    NotInLibrary,
}

/** The rule every history write obeys: a read is written down unless incognito is on for the session or the source. */
public fun shouldRecordHistory(
    sessionIncognitoActive: Boolean,
    sourceAlwaysIncognito: Boolean,
): Boolean = !sessionIncognitoActive && !sourceAlwaysIncognito
