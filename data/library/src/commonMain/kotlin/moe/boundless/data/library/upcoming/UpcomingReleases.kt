package moe.boundless.data.library.upcoming

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.ReleaseEstimate
import moe.boundless.core.model.libraryStatus
import moe.boundless.core.model.parseMangaStatus

/** A saved title that has a release estimate, with what the Upcoming tab shows of it and what its rules read. */
public data class UpcomingTitle(
    val series: SeriesRef,
    val sourceLabel: String,
    val title: String,
    val coverUrl: String?,
    val coverHeaders: Map<String, String>?,
    val contentRating: ContentRating?,
    /** The source's raw status text. */
    val status: String?,
    val medium: SourceMedium?,
    val readCount: Int,
    val unreadCount: Int,
    val lastReadAtEpochMillis: Long,
    val latestChapterAtEpochMillis: Long,
    val pinned: Boolean,
    val estimate: ReleaseEstimate,
    /** The shelves the title is on. Empty for a title on none. */
    val categoryIds: Set<String>,
    /** What a tracker or database last said about the publication, and when ([moe.boundless.core.model.libraryStatus]). */
    val trackerStatus: MangaStatus = MangaStatus.Unknown,
    val trackerStatusAtEpochMillis: Long? = null,
) {
    /** The status its Library card shows: the source's word unless a tracker knows the title is stalled. */
    public val shownStatus: MangaStatus
        get() = libraryStatus(parseMangaStatus(status), trackerStatus, latestChapterAtEpochMillis, trackerStatusAtEpochMillis)
}

/**
 * The titles an update check could say something about the next chapter of: every saved title whose own release dates gave an
 * estimate. The estimate is written by update checks, so a title on a shelf the checks skip never has one. Nothing here throws; a
 * refusal comes back as `AppError.Storage` and the detail goes to the error log.
 */
public interface UpcomingReleases {
    /** Every saved title with an estimate, in no order. */
    public suspend fun titles(): Outcome<List<UpcomingTitle>>
}
