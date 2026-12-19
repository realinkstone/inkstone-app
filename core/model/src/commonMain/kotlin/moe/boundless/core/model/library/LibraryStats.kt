package moe.boundless.core.model.library

/**
 * The numbers a Library card derives from the chapter total and the read marks (the Flutter `unreadCountOf`,
 * `readingProgressOf` and `matchesProgressFilter`). The database keeps their results in columns; this is the one place that
 * computes them, so a column and a test cannot disagree.
 */
public object LibraryStats {
    /** Known chapters minus finished ones, never negative; zero while the total is unknown. */
    public fun unreadCount(
        known: Int?,
        readCount: Int,
    ): Int = if (known == null) 0 else maxOf(0, known - readCount)

    /**
     * Finished chapters plus the open chapter's share, over the known total, in 0 to 1000. [openChapterFraction] is the
     * fraction of the chapter opened last, passed only when that chapter is not already finished, so a chapter is never
     * counted twice. Null while the total is unknown or zero.
     */
    public fun progressPermille(
        known: Int?,
        readCount: Int,
        openChapterFraction: Double?,
    ): Int? {
        if (known == null || known <= 0) return null
        val done = readCount + (openChapterFraction?.coerceIn(0.0, 1.0) ?: 0.0)
        val share = (done / known).coerceIn(0.0, 1.0)
        return (share * PERMILLE).toInt()
    }

    /** Whether a card matches one chip. Completed needs a known total; Started is every read title that is not completed, so none falls between the chips. Downloaded and Tracked are not decided here. */
    public fun matchesProgress(
        filter: LibraryProgressFilter,
        known: Int?,
        readCount: Int,
    ): Boolean =
        when (filter) {
            LibraryProgressFilter.All -> true
            LibraryProgressFilter.Unread -> readCount == 0
            LibraryProgressFilter.Started -> readCount > 0 && !(known != null && known > 0 && readCount >= known)
            LibraryProgressFilter.Completed -> known != null && known > 0 && readCount >= known
            LibraryProgressFilter.Downloaded, LibraryProgressFilter.Tracked -> true
        }

    /** Every known chapter finished, with at least one known. The Continue rail leaves such a title out. */
    public fun isFinished(
        known: Int?,
        readCount: Int,
    ): Boolean = known != null && known > 0 && readCount >= known

    private const val PERMILLE: Double = 1000.0
}
