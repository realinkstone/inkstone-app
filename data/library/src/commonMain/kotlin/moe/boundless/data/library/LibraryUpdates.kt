package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryUpdateProgress
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateStatus

/**
 * Finds new chapters for the saved titles. The one use case behind pull to refresh, Check for Updates, the launch check and
 * the background work of both platforms (design section 11). It is a contract here and an implementation in `feature/library`,
 * because it joins this module with `data/sources`, which no data module may use. A platform scheduler obtains it from the
 * graph, decides the [LibraryUpdateRequest], and posts the [LibraryUpdateReport.notification] it returns.
 */
public interface LibraryUpdateRunner {
    /** What the running check is doing, [LibraryUpdateProgress.Idle] when none runs. */
    public val progress: StateFlow<LibraryUpdateProgress>

    /**
     * Runs one check, or joins the one that is running: a second caller gets the running check's report and starts nothing.
     * A check that does not start (power saving, no connection the settings allow, nothing due) is a success whose
     * report says why. Cancelling the caller stops the check between titles and keeps what it had applied.
     */
    public suspend fun run(request: LibraryUpdateRequest): Outcome<LibraryUpdateReport>
}

/** The record of the last check, kept on this device and never in a backup. */
public interface LibraryUpdateStatusStore {
    /** The last check now and after every change, or null before the first one. */
    public val status: Flow<LibraryUpdateStatus?>

    /** Replaces the stored status with [status]. */
    public suspend fun record(status: LibraryUpdateStatus): Outcome<Unit>
}

/**
 * Facts about a title that other slices own, as the Library chips need them. An implementation that cannot read its store returns
 * an empty set and logs, so the chip shows an empty list and nothing throws out of the module.
 */
public interface TitleMarks {
    /** The titles with at least one downloaded chapter. */
    public suspend fun downloaded(): Set<SeriesRef>

    /** The titles linked to a tracker. */
    public suspend fun tracked(): Set<SeriesRef>

    /** The titles with at least one starred chapter. The stars are the preferences', so a build without them has none. */
    public suspend fun bookmarked(): Set<SeriesRef> = emptySet()
}

/** The titles the reader starred a chapter of. The stars live in the preferences, which the library does not use, so the host binds this. */
public fun interface BookmarkedTitles {
    /** The titles with at least one starred chapter. */
    public suspend fun titles(): Set<SeriesRef>
}

/** [TitleMarks] while neither downloads nor tracking exist: the Downloaded and Tracked chips show an empty list. */
internal object NoTitleMarks : TitleMarks {
    override suspend fun downloaded(): Set<SeriesRef> = emptySet()

    override suspend fun tracked(): Set<SeriesRef> = emptySet()
}
