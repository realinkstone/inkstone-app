package moe.boundless.data.library

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.duplicates.DuplicateCandidate
import moe.boundless.core.model.library.duplicates.DuplicateMergeRequest
import moe.boundless.core.model.library.duplicates.MergeReceipt
import moe.boundless.core.model.library.duplicates.MergeSummary

/**
 * Merge Duplicates (the Flutter `DuplicateMerger`): a book saved twice becomes one card. Nothing is deleted. Each title that goes
 * in becomes a linked source of the kept title, the way Link Another Source does it, so its chapters, read marks, history,
 * downloads and tracker links stay under its own key and one tap on the Sources sheet opens it. The kept title gains the shelves, the
 * pin and the earliest add date of the titles that went in. A merged title is removed on this device only: no removal is recorded for
 * account sync, so its cloud row stays and a pull does not bring it back as a card. The newest merge is held so [undo] can put it back.
 * Failures come back as [Outcome.Failure] with an `AppError.Storage`.
 */
public interface DuplicateMerger {
    /**
     * Every saved title with what ranks it against its copies. [installedSourceIds] are the sources that are installed, so a title
     * whose source is gone is not kept over one that opens.
     */
    public suspend fun candidates(installedSourceIds: Set<String>): Outcome<List<DuplicateCandidate>>

    /**
     * Merges each request in one transaction and holds what it replaced. A title that is no longer saved is left out of its request,
     * and a request with nothing left is skipped.
     */
    public suspend fun merge(requests: List<DuplicateMergeRequest>): Outcome<MergeReceipt>

    /** The merge [undo] would put back, or null when there is none. */
    public suspend fun lastMerge(): Outcome<MergeSummary?>

    /**
     * Puts back the newest merge: the titles come back as cards with their shelves and their own linked sources, and the kept
     * titles lose the shelves, links, pin, score and add date the merge gave them. What was read, linked or filed since stays.
     * Success carries how many titles came back.
     */
    public suspend fun undo(): Outcome<Int>
}
