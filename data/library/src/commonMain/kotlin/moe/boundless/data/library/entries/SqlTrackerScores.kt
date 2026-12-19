package moe.boundless.data.library.entries

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.TrackerScores

/** [TrackerScores] over the `trackerScore` column. The column holds -1 for no score. */
internal class SqlTrackerScores(
    private val access: StoreAccess,
) : TrackerScores {
    private val entries get() = access.database.libraryEntryEntityQueries

    override suspend fun note(
        series: SeriesRef,
        score: Double?,
        overwrite: Boolean,
    ): Outcome<Boolean> {
        if (score == null || !score.isFinite()) return Outcome.Success(false)
        return access.outcome("saving a tracker score") {
            val current = entries.selectTrackerScore(series.sourceId, series.mangaId).executeAsOneOrNull() ?: return@outcome false
            if (current >= 0.0 && !overwrite) return@outcome false
            if (current == score) return@outcome false
            entries.setTrackerScore(score, series.sourceId, series.mangaId)
            true
        }
    }

    // A store that cannot be read answers true, so a failing disk does not silence every refresh.
    override suspend fun isSaved(series: SeriesRef): Boolean =
        when (
            val saved =
                access.outcome("checking a saved title") {
                    entries.selectTrackerScore(series.sourceId, series.mangaId).executeAsOneOrNull() !=
                        null
                }
        ) {
            is Outcome.Success -> saved.value
            is Outcome.Failure -> true
        }
}
