package moe.boundless.data.testing

import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.TitleMarks

/** [TitleMarks] a test fills in. */
public class FakeTitleMarks(
    private val downloadedSet: MutableSet<SeriesRef> = mutableSetOf(),
    private val trackedSet: MutableSet<SeriesRef> = mutableSetOf(),
    private val bookmarkedSet: MutableSet<SeriesRef> = mutableSetOf(),
) : TitleMarks {
    /** Marks [series] as downloaded. */
    public fun download(series: SeriesRef) {
        downloadedSet += series
    }

    /** Marks [series] as linked to a tracker. */
    public fun track(series: SeriesRef) {
        trackedSet += series
    }

    /** Marks [series] as having a starred chapter. */
    public fun bookmark(series: SeriesRef) {
        bookmarkedSet += series
    }

    override suspend fun downloaded(): Set<SeriesRef> = downloadedSet.toSet()

    override suspend fun bookmarked(): Set<SeriesRef> = bookmarkedSet.toSet()

    override suspend fun tracked(): Set<SeriesRef> = trackedSet.toSet()
}
