package moe.boundless.data.library.backup.history

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.map
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.library.HistoryRecord

/**
 * The History and Read Chapters section of a backup: the reading history, the chapters marked read, the chapter numbers a
 * foreign import knew were read, and the reading time banked from rows that aged out (backup design 4.1, 5 and 6.3). The restore
 * is a merge, never a replace and never a delete:
 *
 * - A history row is keyed by `(source, manga, chapter)`. A row without a chapter id (`""`, as the reader gives it) is dropped
 *   and counted unreadable. A missing row is inserted with no content rating. A present row is replaced only when the file's
 *   `timestamp` is strictly newer: the labels, title, subtitle, chapter number, progress, novel flag and both times come from the
 *   file, the reading time is the larger of the two, and the local cover and chapter index stay. Otherwise nothing changes. A
 *   row repeated in the file behaves as present.
 * - The bank becomes the larger of the local and the file's value before the cap is applied.
 * - The table then holds at most [MAX_ROWS] rows, newest first. A local row pushed out is banked, as the recorder does. A row of
 *   the file that does not make the cap is dropped and not banked, so a second restore of the same file changes nothing.
 * - Read marks are a union, written with time 0 (an imported mark is never counted toward a goal) for saved titles and for
 *   titles that are not saved. The read count, unread count, last read time and progress of every saved title whose marks or
 *   history changed are refreshed in the same transaction.
 * - Imported chapter numbers are a union.
 *
 * Nothing here throws. A failure comes back as `AppError.Storage`, a read that cannot fail gives an empty answer and goes to the
 * error log, and cancellation is always rethrown.
 */
public interface HistoryBackup {
    /** How much an export would write now, for the progress totals. Zero when the read fails. */
    public suspend fun counts(): HistoryBackupCounts

    /** The reading time banked from rows that aged out. Zero when nothing was banked yet. */
    public suspend fun bankedMs(): Outcome<Long>

    /**
     * Every history row, newest first, in pages of [PAGE_SIZE]. The table holds [MAX_ROWS] rows at most, so it is read in one
     * pass. The flow ends after a failure, which is its last element.
     */
    public fun exportHistory(): Flow<Outcome<List<HistoryRecord>>>

    /**
     * The chapters read, in pages of up to [TITLES_PER_PAGE] titles in key order, each title with all of its chapter ids in
     * order, so no title is split over two pages. The flow ends after a failure, which is its last element.
     */
    public fun exportReadMarks(): Flow<Outcome<List<ReadMarkGroup>>>

    /** The chapters read with the time each was marked, paged like [exportReadMarks]. A time not known is 0. */
    public fun exportReadMarkTimes(): Flow<Outcome<List<ReadMarkTimes>>> =
        exportReadMarks().map { page -> page.map { groups -> groups.map { ReadMarkTimes(it.series, it.chapterIds.associateWith { 0L }) } } }

    /** The imported chapter numbers, paged and ordered like [exportReadMarks]. */
    public fun exportImportedNumbers(): Flow<Outcome<List<ImportedNumbers>>>

    /**
     * What [merge] would do with the same arguments right now, without writing, cap included: a row that would be dropped for
     * the cap counts as unchanged, so a preview of a file after its merge reports nothing to add. History rows are the primary
     * kind (`toAdd`, `toUpdate`, `unchanged`); read marks and imported numbers to add are `secondaryToAdd`. Every sequence is
     * read once, outside a transaction, so a preview never holds the write lock while it walks a file.
     */
    public suspend fun preview(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup> = emptySequence(),
        importedNumbers: Sequence<ImportedNumbers> = emptySequence(),
        bankedMs: Long = 0L,
    ): Outcome<SectionPreview>

    /**
     * Applies the file in one transaction: either all of it or none. The sequences are read inside the transaction, history
     * first. [isActive] is asked every [CHECKPOINT] records (history rows, read marks and numbers together), and a false answer
     * (or a cancelled caller) throws a `CancellationException` that rolls the transaction back. [onProgress] gets the number of
     * records done at the same points and once more at the end; it must not block.
     */
    public suspend fun merge(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup> = emptySequence(),
        importedNumbers: Sequence<ImportedNumbers> = emptySequence(),
        bankedMs: Long = 0L,
        onProgress: (done: Int) -> Unit = {},
        isActive: () -> Boolean = { true },
    ): Outcome<HistoryMerge>

    /** The sizes the contract works in. */
    public companion object {
        /** The most history rows the table keeps (the Flutter `maxEntries`). */
        public const val MAX_ROWS: Int = 3000

        /** History rows in one page of an export. */
        public const val PAGE_SIZE: Int = 500

        /** Titles in one page of read marks or imported numbers. */
        public const val TITLES_PER_PAGE: Int = 100

        /** Records between two cancellation checks and two progress reports of a merge. */
        public const val CHECKPOINT: Int = 500
    }
}

/** The chapters of [series] marked read, each with the time it was marked (0 when it is not known). */
public data class ReadMarkTimes(
    val series: SeriesRef,
    val readAt: Map<String, Long>,
)

/** How much a history export holds, for the progress totals. */
public data class HistoryBackupCounts(
    /** History rows. */
    val history: Int,
    /** Chapters marked read. */
    val readMarks: Int,
    /** Imported chapter numbers. */
    val importedNumbers: Int,
)
