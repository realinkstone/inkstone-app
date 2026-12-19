package moe.boundless.feature.library.update

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation

/** What a check has settled and not yet written: the observations of answered titles and the titles that did not answer. */
internal class PendingBatch {
    /** One write's worth, taken out of the batch. */
    class Taken(
        val observations: List<ChapterObservation>,
        val failed: List<SeriesRef>,
    )

    private var observations = ArrayList<ChapterObservation>()
    private var failed = ArrayList<SeriesRef>()

    val size: Int get() = observations.size + failed.size
    val isEmpty: Boolean get() = size == 0

    fun add(observation: ChapterObservation) {
        observations += observation
    }

    fun addFailed(series: SeriesRef) {
        failed += series
    }

    /** Empties the batch and returns what it held, or null when it held nothing. */
    fun take(): Taken? {
        if (isEmpty) return null
        val taken = Taken(observations, failed)
        observations = ArrayList()
        failed = ArrayList()
        return taken
    }
}
