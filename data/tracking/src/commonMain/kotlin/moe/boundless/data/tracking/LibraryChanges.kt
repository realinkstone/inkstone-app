package moe.boundless.data.tracking

import moe.boundless.core.model.tracking.TrackLibraryEntry

/** One change of the reader's list at a tracker that keeps a change feed, keyed by the tracker's own id for the title. */
public sealed interface LibraryChange {
    public val remoteId: String

    /** The entry as it is now, whole. */
    public data class Upsert(
        override val remoteId: String,
        val entry: TrackLibraryEntry,
    ) : LibraryChange

    /** The title is no longer on the list. */
    public data class Delete(
        override val remoteId: String,
    ) : LibraryChange
}

/**
 * One page of a change feed. [changes] are in the order the tracker sent them, so the last one for a title wins. [cursor] is what to
 * send for the page after this one, and [more] says whether to ask now. Keep the cursor only once the page is applied.
 */
public data class LibraryChangesPage(
    val changes: List<LibraryChange>,
    val cursor: String,
    val more: Boolean,
)
