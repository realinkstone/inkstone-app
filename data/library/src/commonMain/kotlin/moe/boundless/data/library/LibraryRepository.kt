package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.ObservationResult
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.library.libraryKey

/**
 * The saved titles and the edits of them. Implemented over SQLite (design section 7): one row per title keyed by source and
 * manga id exactly as the Flutter app and its backups key a title, bulk edits in one transaction. The lists the Library tab
 * draws are read through [LibraryPages]. Failures come back as [Outcome.Failure] with an `AppError.Storage`. The reads that
 * return a plain value or a flow ([get], [observeSaved], [observeCount], [observeSavedKeys]) cannot, so when the database
 * refuses they give null, false, zero or an empty set and put the detail in the `ErrorLog`; nothing throws out of the module.
 */
public interface LibraryRepository {
    /** Whether [series] is saved, now and after every change. */
    public fun observeSaved(series: SeriesRef): Flow<Boolean>

    /** How many titles are saved, now and after every change. */
    public fun observeCount(): Flow<Int>

    /**
     * The [libraryKey] of every saved title, now and after every change in the set (a write that leaves the set as it was, such
     * as a pin or a read mark, emits nothing). One covering index scan, so a screen that lists titles which may or may not be
     * saved, such as History, asks one question for all of them and never one per title.
     */
    public fun observeSavedKeys(): Flow<Set<String>>

    /** The stored record of [series], or null when it is not saved or the database cannot be read (logged). */
    public suspend fun get(series: SeriesRef): LibraryEntry?

    /**
     * Saves a title. Saving a title that is already saved changes nothing and returns it. The maintained counts start from the
     * read marks and history the title already has, so a title the reader read before saving shows its progress at once.
     */
    public suspend fun add(entry: NewLibraryEntry): Outcome<LibraryEntry>

    /**
     * Removes titles with their shelf memberships and release estimates, in one transaction. Success carries how many were
     * removed; a title that was not saved counts for nothing. Read marks and history stay. There is no undo: the heart removes
     * at once and a bulk removal is confirmed first.
     */
    public suspend fun remove(series: Collection<SeriesRef>): Outcome<Int>

    /** Pins or unpins titles. Success carries how many changed. */
    public suspend fun setPinned(
        series: Collection<SeriesRef>,
        pinned: Boolean,
    ): Outcome<Int>

    /**
     * Applies what an update check saw, in one transaction: chapter totals (a total only moves up; the first one is a quiet
     * baseline), new chapter counts, latest release dates, release estimates, and the time the title was checked. The unread
     * counts follow. Success lists the titles whose new chapter count rose.
     */
    public suspend fun applyObservations(
        observations: List<ChapterObservation>,
        checkedAtEpochMillis: Long,
    ): Outcome<ObservationResult>

    /** Records that update checks asked about [series] at [checkedAtEpochMillis] and got no chapter list, so they rotate on. */
    public suspend fun markChecked(
        series: Collection<SeriesRef>,
        checkedAtEpochMillis: Long,
    ): Outcome<Unit>

    /**
     * The series page saw a chapter list of [count] chapters. Same rule as an update check's total, but never an arrival, and
     * then the new chapters count to zero: the reader is looking at the list. A title that is not saved is left alone.
     */
    public suspend fun noteViewed(
        series: SeriesRef,
        count: Int,
    ): Outcome<Unit>

    /**
     * Puts every title's new chapter count back to zero (Clear Updates Feed with the badges). The unread counts are not touched.
     * Success is how many titles had a new chapter count.
     */
    public suspend fun clearAllNewChapters(): Outcome<Int>

    /** Every saved title as the few columns an update check needs, the title checked longest ago first. */
    public suspend fun updateCandidates(): Outcome<List<UpdateCandidate>>
}

/**
 * The lists of the Library tab, read apart from the edits so each has its own implementation and tests. Pages are keyset
 * pages (never OFFSET) over indexed columns; an ordering that has no index is made in memory from a light key list (design
 * section 7.4). Failures come back as [Outcome.Failure] with an `AppError.Storage`.
 */
public interface LibraryPages {
    /**
     * Ticks after every committed write to the saved titles, the shelves or the memberships, which includes everything that
     * can change a page: a title added, removed, pinned or filed, a shelf renamed or given other options, a new chapter count,
     * and a read mark or a history row of a saved title (they move its maintained counts). There is no value behind a tick, so
     * nothing is deduplicated: a write that changes nothing a page shows still ticks. A burst of writes collapses into one tick
     * (the flow is conflated) and nothing is emitted on collection. The state holder runs its pages again on a tick only while
     * its screen is started and at most once per half second (design section 6), because a reader that saves its place every
     * few seconds ticks it just as often.
     */
    public val changes: Flow<Unit>

    /**
     * One page of [query]: at most [limit] rows after [after] (null for the first page), pinned titles first. [visibility]
     * drops rows the content rules hide; the page asks the database for more until it holds [limit] rows, the table ends
     * or it has read its bound, so a rule that hides few titles costs one query. The first page also carries the pinned titles,
     * all of them.
     *
     * When the rule hides many, a call that reached its bound returns fewer than [limit] rows, even none, with a cursor
     * ([LibraryPage.next] not null): that is not the end, and the caller asks again from the cursor. The Downloaded and Tracked
     * chips are a set of keys from [TitleMarks]: an empty set gives an empty last page without reading the table.
     */
    public suspend fun page(
        query: LibraryQuery,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility = LibraryVisibility.All,
    ): Outcome<LibraryPage>

    /** The Continue Reading rail: at most [limit] titles in the order of History, finished and never started ones left out. */
    public suspend fun continueReading(
        limit: Int,
        visibility: LibraryVisibility = LibraryVisibility.All,
    ): Outcome<List<LibraryRow>>

    /** The sources that have saved titles, most titles first, for the source filter. */
    public suspend fun sourceOptions(): Outcome<List<LibrarySourceOption>>

    /** The rows for [series], in the order given, leaving out titles that are not saved. For a selection. */
    public suspend fun rows(series: Collection<SeriesRef>): Outcome<List<LibraryRow>>
}
