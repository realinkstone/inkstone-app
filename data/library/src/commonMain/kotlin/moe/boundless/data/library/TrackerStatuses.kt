package moe.boundless.data.library

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef

/**
 * What a tracker or database last said about a saved title's publication, kept on its row so the Library card and its status
 * filter say what the series page says (see [moe.boundless.core.model.libraryStatus]).
 */
public interface TrackerStatuses {
    /**
     * Records that a tracker said [status] about [series] at [answeredAtEpochMillis]. [MangaStatus.Unknown], a database that knows
     * the title but says nothing read as a status, clears the last word, as the series page then shows the source's own; a caller
     * whose database does not know the title at all does not call, and the last word stays. A title that is not saved is left
     * alone. Success carries whether a row was written.
     */
    public suspend fun note(
        series: SeriesRef,
        status: MangaStatus,
        answeredAtEpochMillis: Long,
    ): Outcome<Boolean>
}
