package moe.boundless.data.reader.backup

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.SectionPreview

/**
 * The novel marks of a backup (backup design 4.2 and 6.3): the notes, highlights and bookmarks of the novel reader, which the
 * Flutter file keeps in the `novel_marks_store_v1` blob (see [NovelMarksBlob]). A restore is a merge and never a delete:
 *
 * - The key of a mark is its id. A mark that is not here is inserted into the title the file puts it under.
 * - A mark that is here is replaced, content and times, when the file's `updatedAt` is larger, and left alone otherwise. It
 *   stays in the title it is in. A mark repeated in the file behaves as one that is already here.
 * - A mark with no id or no title is skipped, as is one that does not fit in a title that already holds
 *   `NovelMark.MAX_PER_TITLE` marks. Text is cut to its limits, so a file cannot store more than the reader could.
 *
 * Removals of the Flutter file are ignored: a removal here is a hard delete, so there is nothing to merge them with.
 *
 * Nothing here throws. A refusal comes back as `AppError.Storage` with a sentence that is safe to show, the detail goes to the
 * error log, and cancellation is always rethrown.
 */
public interface NovelMarksBackup {
    /** How many marks an export would write now, for the progress totals. Zero when the read fails. */
    public suspend fun count(): Int

    /**
     * Every mark in key order, as an export writes them. The marks are read in pages of [PAGE_SIZE] inside one transaction and
     * held, because the Flutter format keeps all of them in one blob of the `stores` map anyway.
     */
    public suspend fun export(): Outcome<Sequence<NovelMarkRecord>>

    /** What [merge] would do with the same [marks] right now, without writing. [marks] is read once. */
    public suspend fun preview(marks: Sequence<NovelMarkRecord>): Outcome<SectionPreview>

    /**
     * Applies the file in one transaction: either all of it or none. [marks] is read inside the transaction. [isActive] is asked
     * every [CHECKPOINT] marks, and a false answer (or a cancelled caller) throws a `CancellationException` that rolls the
     * transaction back. [onProgress] gets the number of marks done at the same points and once more at the end.
     */
    public suspend fun merge(
        marks: Sequence<NovelMarkRecord>,
        onProgress: (done: Int) -> Unit = {},
        isActive: () -> Boolean = { true },
    ): Outcome<NovelMarksMerge>

    /** The sizes the contract works in. */
    public companion object {
        /** Marks in one page of an export. */
        public const val PAGE_SIZE: Int = 500

        /** Marks between two cancellation checks and two progress reports of a merge. */
        public const val CHECKPOINT: Int = 500
    }
}
