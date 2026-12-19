package moe.boundless.data.library.entries

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.TrackerStatuses

/** [TrackerStatuses] over the `trackerStatus` and `trackerStatusAtEpochMillis` columns. A status is stored by its name; Unknown is none. */
internal class SqlTrackerStatuses(
    private val access: StoreAccess,
) : TrackerStatuses {
    private val entries get() = access.database.libraryEntryEntityQueries

    override suspend fun note(
        series: SeriesRef,
        status: MangaStatus,
        answeredAtEpochMillis: Long,
    ): Outcome<Boolean> {
        return access.outcome("saving a tracker status") {
            if (entries.isSaved(series.sourceId, series.mangaId).executeAsOne() == 0L) return@outcome false
            if (status == MangaStatus.Unknown) {
                entries.setTrackerStatus(null, null, series.sourceId, series.mangaId)
            } else {
                entries.setTrackerStatus(status.name, answeredAtEpochMillis, series.sourceId, series.mangaId)
            }
            true
        }
    }
}
