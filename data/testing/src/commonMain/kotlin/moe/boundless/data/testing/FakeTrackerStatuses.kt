package moe.boundless.data.testing

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.TrackerStatuses

/**
 * [TrackerStatuses] in memory, following the rules of the database one: a word is kept only for a saved title, and
 * [MangaStatus.Unknown] clears it. Built with no library, every title counts as saved.
 */
public class FakeTrackerStatuses(
    private val saved: (SeriesRef) -> Boolean = { true },
) : TrackerStatuses {
    public constructor(library: FakeLibrary) : this({ series -> library.savedEntries().any { it.series == series } })

    /** The word kept per title, with the time it came. */
    public val words: MutableMap<SeriesRef, Pair<MangaStatus, Long>> = mutableMapOf()

    override suspend fun note(
        series: SeriesRef,
        status: MangaStatus,
        answeredAtEpochMillis: Long,
    ): Outcome<Boolean> {
        if (!saved(series)) return Outcome.Success(false)
        if (status == MangaStatus.Unknown) words.remove(series) else words[series] = status to answeredAtEpochMillis
        return Outcome.Success(true)
    }
}
