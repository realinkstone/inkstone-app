package moe.boundless.data.library

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef

/** The score a tracker gives a saved title, kept on its row so the Library can badge and sort by it. */
public interface TrackerScores {
    /**
     * Records [score], on a scale of 0 to 10, for [series]. Null does nothing. Without [overwrite] a score already there is kept,
     * so a tracker read never replaces one the reader set. A title that is not saved is left alone. Success carries whether the row changed.
     */
    public suspend fun note(
        series: SeriesRef,
        score: Double?,
        overwrite: Boolean = false,
    ): Outcome<Boolean>

    /**
     * Whether [series] is saved in this app. Links are account wide and the Boundless Player shares the account, so a link may name a
     * title of the other app, which this app must not look up. True by default, for a store that holds no such rows.
     */
    public suspend fun isSaved(series: SeriesRef): Boolean = true
}
