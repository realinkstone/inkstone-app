package moe.boundless.data.library.backup.history

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.TrackingLink

/**
 * The links from a title to its entry in a tracker (backup design 4.1 and 6.3). A link is a pointer: it is stored whether or not
 * a tracker is signed in, for a saved title or not. It backs the Tracked chip of the Library through `TitleMarks.tracked`.
 *
 * The restore is a merge. The key is `(source, manga, tracker)`: a missing link is inserted, a present one is kept even when the
 * file names another media id, and a link repeated in the file behaves as present. A link with an empty id or a tracker name this
 * build does not know is counted unreadable and skipped.
 *
 * Nothing here throws. A failure comes back as `AppError.Storage`, a read that cannot fail gives an empty answer and goes to the
 * error log, and cancellation is always rethrown.
 */
public interface TrackingLinks {
    /** Every link in key order now and after every change. A read that fails gives an empty list and goes to the error log. */
    public fun observe(): Flow<List<TrackingLink>>

    /** The links of [series], by tracker name. */
    public suspend fun forTitle(series: SeriesRef): Outcome<List<TrackingLink>>

    /** The titles with at least one link, which the Tracked chip shows. */
    public suspend fun linkedTitles(): Outcome<Set<SeriesRef>>

    /** How many links an export would write now, for the progress totals. Zero when the read fails. */
    public suspend fun count(): Int

    /** Every link in key order, in pages of [PAGE_SIZE]. The flow ends after a failure, which is its last element. */
    public fun export(): Flow<Outcome<List<TrackingLink>>>

    /** What [merge] would do with the same [links] right now, without writing. [links] is read once, outside a transaction. */
    public suspend fun preview(links: Sequence<TrackingLink>): Outcome<SectionPreview>

    /**
     * Applies the file in one transaction: either all of it or none. [links] is read inside the transaction. [isActive] is asked
     * every [CHECKPOINT] records, and a false answer (or a cancelled caller) throws a `CancellationException` that rolls the
     * transaction back. [onProgress] gets the number of records done at the same points and once more at the end.
     */
    public suspend fun merge(
        links: Sequence<TrackingLink>,
        onProgress: (done: Int) -> Unit = {},
        isActive: () -> Boolean = { true },
    ): Outcome<TrackingMerge>

    /** The sizes the contract works in. */
    public companion object {
        /** Links in one page of an export. */
        public const val PAGE_SIZE: Int = 500

        /** Records between two cancellation checks and two progress reports of a merge. */
        public const val CHECKPOINT: Int = 500
    }
}

/** What [TrackingLinks.merge] did. Every record of the file is counted once. */
public data class TrackingMerge(
    /** Links inserted. */
    val added: Int,
    /** Links whose key was already here, or repeated in the file: kept as they are. */
    val kept: Int,
    /** Links with an empty id or an unknown tracker name, which were skipped. */
    val unreadable: Int,
) {
    /** The counts as a preview shows them, which a preview of the same state equals. */
    public fun asPreview(): SectionPreview = SectionPreview(toAdd = added, unchanged = kept, unreadable = unreadable)
}
