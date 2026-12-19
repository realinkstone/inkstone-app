package moe.boundless.data.library.sync

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry

/** A title the reader removed, and when. Account sync tells the cloud about it, and ignores it once the title is saved again. */
public data class LibraryTombstone(
    val series: SeriesRef,
    val deletedAtEpochMillis: Long,
)

/** What account sync needs of the library beyond saving and removing titles. */
public interface LibrarySyncStore {
    /** Every title the reader removed. */
    public suspend fun tombstones(): Outcome<List<LibraryTombstone>>

    /**
     * Applies the cloud's row to each title of [entries] that is saved here with an older `updatedAtEpochMillis`: its title, cover,
     * headers, genres, status and update time. Counts, shelves, pin and read state stay. Success carries how many titles changed.
     */
    public suspend fun applyCloudUpdates(entries: List<LibraryEntry>): Outcome<Int>
}
