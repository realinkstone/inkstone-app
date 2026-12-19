package moe.boundless.data.library.entries

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.database.sql.SelectObservationState
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterCounts
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.StoredNames
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.library.sql.toKnownTotal

/**
 * The writes of an update check and of a viewed chapter list, one title at a time. Both go through [ChapterCounts], so the
 * check and the series page agree on what is new, and both leave `updatedAtEpochMillis` alone: a passive refresh must not make
 * this device look newer than another device's real edits. Every method runs inside the caller's transaction.
 */
internal class ObservationWriter(
    database: BoundlessDatabase,
    private val stats: SeriesStats,
) {
    private val entries = database.libraryEntryEntityQueries
    private val estimates = database.releaseEstimateEntityQueries

    /** What one observation did to a saved title. */
    class Applied(
        val arrival: NewChapterArrival?,
        /** The total, the new chapter count or the newest chapter date moved. */
        val changed: Boolean,
    )

    /** Applies [observation], or returns null when the title is not saved. */
    fun apply(
        observation: ChapterObservation,
        checkedAt: Long,
    ): Applied? {
        val series = observation.series
        val state = entries.selectObservationState(series.sourceId, series.mangaId).executeAsOneOrNull() ?: return null
        var changed = false
        var arrival: NewChapterArrival? = null
        val observed = observation.count
        if (observed != null) {
            val change = moveTotal(series, state, observed, keepNew = true)
            if (change != null) {
                changed = true
                arrival = change.gained?.let { NewChapterArrival(series, state.title, it, StoredNames.ratingOf(state.contentRating)) }
            }
        }
        // A source that dates nothing still has its new chapter placed in the Updates feed: it was found now.
        val latest = observation.latestChapterAtEpochMillis ?: if (arrival != null) checkedAt else null
        if (latest != null && latest > state.latestChapterAtEpochMillis) {
            entries.setLatestChapterAt(latest, series.sourceId, series.mangaId)
            changed = true
        }
        val estimate = observation.estimate
        if (estimate == null) {
            estimates.delete(series.sourceId, series.mangaId)
        } else {
            estimates.upsert(
                sourceId = series.sourceId,
                mangaId = series.mangaId,
                intervalMs = estimate.intervalMs,
                nextExpectedAtEpochMillis = estimate.nextExpectedAtEpochMillis,
                sampleSize = estimate.sampleSize.toLong(),
                confidence = estimate.confidence.name,
                deviationMs = estimate.deviationMs,
                habitualWeekday = estimate.habitualWeekday.toLong(),
            )
        }
        entries.markChecked(checkedAt, series.sourceId, series.mangaId)
        return Applied(arrival, changed)
    }

    /** The series page saw [count] chapters: the same total rule, never an arrival, and the new chapters clear. */
    fun view(
        series: SeriesRef,
        count: Int,
    ) {
        val state = entries.selectObservationState(series.sourceId, series.mangaId).executeAsOneOrNull() ?: return
        if (moveTotal(series, state, count, keepNew = false) == null) entries.clearNewChapters(series.sourceId, series.mangaId)
    }

    /** Writes the change [observed] makes to the total, with the unread count and progress that follow it, or nothing. */
    private fun moveTotal(
        series: SeriesRef,
        state: SelectObservationState,
        observed: Int,
        keepNew: Boolean,
    ): ChapterCounts.Change? {
        val change = ChapterCounts.observe(state.knownChapterCount.toKnownTotal(), state.newChapterCount.toInt(), observed) ?: return null
        val values = stats.compute(series, change.known)
        entries.updateChapterCounts(
            knownChapterCount = change.known.toLong(),
            newChapterCount = if (keepNew) change.newCount.toLong() else 0L,
            unreadCount = values.unreadCount.toLong(),
            progressPermille = values.progressPermille?.toLong(),
            sourceId = series.sourceId,
            mangaId = series.mangaId,
        )
        return change
    }
}
