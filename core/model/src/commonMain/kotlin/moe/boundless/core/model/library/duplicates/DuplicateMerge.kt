package moe.boundless.core.model.library.duplicates

import moe.boundless.core.model.SeriesRef

/** One book to merge: the title to keep and the titles that go into it. */
public data class DuplicateMergeRequest(
    val keeper: SeriesRef,
    val losers: List<SeriesRef>,
)

/** What a merge did. */
public data class MergeReceipt(
    val groups: Int,
    /** Titles that no longer show on their own. */
    val titles: Int,
    /** Shelves the kept titles gained from them. */
    val shelves: Int,
) {
    public companion object {
        public val None: MergeReceipt = MergeReceipt(groups = 0, titles = 0, shelves = 0)
    }
}

/** The merge an undo would put back. */
public data class MergeSummary(
    val groups: Int,
    val titles: Int,
    val mergedAtEpochMillis: Long,
)
