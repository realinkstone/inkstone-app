package moe.boundless.data.library.upcoming

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseEstimate
import moe.boundless.core.model.library.StoredNames
import moe.boundless.data.library.entries.EntryJson
import moe.boundless.data.library.entries.StoreAccess

/** [UpcomingReleases] over the estimates the update checks write and the saved titles they belong to, read in one transaction. */
internal class SqlUpcomingReleases(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
) : UpcomingReleases {
    private val store = StoreAccess(database, dispatchers, errorLog)
    private val estimates = database.releaseEstimateEntityQueries
    private val memberships = database.libraryEntryCategoryEntityQueries

    override suspend fun titles(): Outcome<List<UpcomingTitle>> =
        store.outcome("reading the upcoming releases") {
            val shelves = HashMap<String, MutableSet<String>>()
            for (row in memberships.selectAllMemberships().executeAsList()) {
                shelves.getOrPut(row.libraryKey) { HashSet() } += row.categoryId
            }
            estimates
                .selectUpcoming {
                    sourceId,
                    mangaId,
                    sourceLabel,
                    title,
                    coverUrl,
                    headers,
                    rating,
                    status,
                    medium,
                    read,
                    unread,
                    lastRead,
                    latest,
                    pinned,
                    interval,
                    next,
                    samples,
                    confidence,
                    deviation,
                    weekday,
                    trackerStatus,
                    trackerStatusAt,
                    ->
                    UpcomingTitle(
                        series = SeriesRef(sourceId, mangaId),
                        sourceLabel = sourceLabel,
                        title = title,
                        coverUrl = coverUrl,
                        coverHeaders = EntryJson.decodeHeaders(headers),
                        contentRating = StoredNames.ratingOf(rating),
                        status = status,
                        medium = StoredNames.mediumOf(medium),
                        readCount = read.toInt(),
                        unreadCount = unread.toInt(),
                        lastReadAtEpochMillis = lastRead,
                        latestChapterAtEpochMillis = latest,
                        pinned = pinned != 0L,
                        estimate =
                            ReleaseEstimate(
                                intervalMs = interval,
                                nextExpectedAtEpochMillis = next,
                                sampleSize = samples.toInt(),
                                confidence = ReleaseConfidence.entries.firstOrNull { it.name == confidence } ?: ReleaseConfidence.Low,
                                deviationMs = deviation,
                                habitualWeekday = weekday.toInt(),
                            ),
                        categoryIds = shelves["$sourceId:$mangaId"].orEmpty(),
                        trackerStatus = MangaStatus.entries.firstOrNull { it.name == trackerStatus } ?: MangaStatus.Unknown,
                        trackerStatusAtEpochMillis = trackerStatusAt,
                    )
                }.executeAsList()
        }
}
