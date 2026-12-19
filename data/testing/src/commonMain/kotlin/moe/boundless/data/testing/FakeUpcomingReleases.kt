package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseEstimate
import moe.boundless.data.library.upcoming.UpcomingReleases
import moe.boundless.data.library.upcoming.UpcomingTitle

/** [UpcomingReleases] over a list a test sets, so the tab's rules can be run without a database. */
public class FakeUpcomingReleases(
    public var titles: List<UpcomingTitle> = emptyList(),
) : UpcomingReleases {
    /** When set, the read fails with this error. */
    public var failWith: AppError? = null

    override suspend fun titles(): Outcome<List<UpcomingTitle>> = failWith?.let { Outcome.Failure(it) } ?: Outcome.Success(titles)
}

/** A title with an estimate for a test: only what a test names differs from the plain one. */
public fun testUpcoming(
    id: String,
    nextExpectedAt: Long,
    intervalMs: Long = 7L * 24 * 60 * 60 * 1000,
    confidence: ReleaseConfidence = ReleaseConfidence.High,
    deviationMs: Long = 0L,
    habitualWeekday: Int = 0,
    status: String? = "ongoing",
    readCount: Int = 5,
    unreadCount: Int = 0,
    pinned: Boolean = false,
    sourceId: String = "ext",
    categoryIds: Set<String> = emptySet(),
    lastReadAt: Long = 1L,
    latestAt: Long? = null,
): UpcomingTitle =
    UpcomingTitle(
        series = SeriesRef(sourceId, id),
        sourceLabel = "Ext",
        title = "Title $id",
        coverUrl = null,
        coverHeaders = null,
        contentRating = null,
        status = status,
        medium = null,
        readCount = readCount,
        unreadCount = unreadCount,
        lastReadAtEpochMillis = lastReadAt,
        latestChapterAtEpochMillis = latestAt ?: (nextExpectedAt - intervalMs),
        pinned = pinned,
        estimate = ReleaseEstimate(intervalMs, nextExpectedAt, 6, confidence, deviationMs, habitualWeekday),
        categoryIds = categoryIds,
    )
