package moe.boundless.core.model.library

/**
 * The rule that turns a chapter total a source reported into the stored total and the new chapter count (the Flutter
 * `noteChapterCount` and `newlyArrivedChapterCount`, for one source). It is the one definition: the database and the fakes
 * both apply it, so an update check and the series page agree on what "new" means.
 */
public object ChapterCounts {
    /** What changes in a saved title when a source reports [observed] chapters. */
    public data class Change(
        /** The stored total after the report. */
        val known: Int,
        /** The new chapter count after the report. */
        val newCount: Int,
        /** How many chapters arrived, or null when this was the first total ever seen (a quiet baseline, not news). */
        val gained: Int?,
    )

    /**
     * The change [observed] makes to a title whose total is [known] and whose new chapter count is [newCount], or null when
     * nothing changes. A total only moves up: a source that lists fewer chapters than before (a removed chapter, a half
     * loaded list) changes nothing. The first total is a baseline: a title saved with 40 chapters was never "40 new".
     */
    public fun observe(
        known: Int?,
        newCount: Int,
        observed: Int,
    ): Change? {
        if (known == null) return Change(known = observed, newCount = newCount, gained = null)
        if (observed <= known) return null
        return Change(known = observed, newCount = newCount + (observed - known), gained = observed - known)
    }
}
