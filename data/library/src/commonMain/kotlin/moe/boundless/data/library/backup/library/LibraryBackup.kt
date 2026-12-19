package moe.boundless.data.library.backup.library

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.library.LibraryEntry

/**
 * The library half of a backup: the saved titles, their shelves and the order a reader gave the titles of a shelf (backup design
 * 5, 6.2 to 6.4). The restore is a merge and never a replace or a delete (6.3):
 *
 * - A shelf is matched by name ignoring case and surrounding spaces. A match is only an id remap and changes nothing. No match
 *   creates the shelf with the four options of the file, after the shelves already here and in the order of the file's
 *   `sortOrder`, keeping the file's id when it is uuid shaped and unused and a fresh uuid otherwise. A shelf the Flutter app had
 *   deleted is dropped.
 * - A title missing here is inserted exactly as the file says. A title present gains the shelves it lacks (it never loses one)
 *   and its update time moves to now when it gained one. A title repeated in the file behaves as present.
 *
 * Nothing here throws. A failure comes back as `AppError.Storage`, a read that cannot fail gives an empty answer and goes to the
 * error log, and cancellation is always rethrown.
 */
public interface LibraryBackup {
    /** How many titles and shelves an export would write now, for the progress totals. Zero when the read fails. */
    public suspend fun counts(): LibraryBackupCounts

    /**
     * Every saved title in keyset pages of [PAGE_SIZE] by primary key, each with the ids of its shelves, so no more than a page is
     * held. The three stored sentinels are null again (no chapter total, no score, no latest chapter) and the rating and the
     * medium are read back from their stored names. The flow ends after a failure, which is its last element.
     */
    public fun export(): Flow<Outcome<BackupLibraryPage>>

    /** The shelves in the order of the tab rail, each with its `manualOrder`: the titles the reader placed, in their order. */
    public suspend fun categories(): Outcome<List<BackupCategory>>

    /**
     * What [merge] would do with the same arguments right now, without writing. The counts come from the rules [merge] follows,
     * so they are the counts it reports. [library] is read once, inside a read transaction on the io dispatcher.
     */
    public suspend fun preview(
        categories: List<BackupCategory>,
        library: Sequence<LibraryEntry>,
    ): Outcome<SectionPreview>

    /**
     * Applies the file in one transaction: either all of it or none. [library] is read from the sequence inside the
     * transaction. [isActive] is asked every [CHECKPOINT] records, and a false answer (or a cancelled caller) throws a
     * `CancellationException` that rolls the transaction back. [onProgress] gets the number of records done at the same
     * points and once more at the end; it must not block.
     */
    public suspend fun merge(
        categories: List<BackupCategory>,
        library: Sequence<LibraryEntry>,
        onProgress: (done: Int) -> Unit = {},
        isActive: () -> Boolean = { true },
    ): Outcome<LibraryMerge>

    /**
     * Gives the saved titles that still have no medium the one in [media] and leaves every other title alone. A key is a title
     * (`sourceId:mangaId`, the list key) or, with no colon, a source id for all of its titles still without one; a title key
     * wins over its source. Success carries how many titles were filled.
     */
    public suspend fun fillMedium(media: Map<String, SourceMedium>): Outcome<Int>

    /** The sizes the contract works in. */
    public companion object {
        /** Titles in one page of an export. */
        public const val PAGE_SIZE: Int = 500

        /** Records between two cancellation checks and two progress reports of a merge. */
        public const val CHECKPOINT: Int = 500
    }
}

/** How much a library export holds, for the progress totals. */
public data class LibraryBackupCounts(
    /** Saved titles. */
    val titles: Int,
    /** Shelves. */
    val categories: Int,
)
