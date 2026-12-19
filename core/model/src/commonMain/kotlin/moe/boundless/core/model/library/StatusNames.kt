package moe.boundless.core.model.library

import moe.boundless.core.model.MangaStatus

/**
 * The raw status texts, upper case, that [moe.boundless.core.model.parseMangaStatus] reads as each status. The Library stores a
 * title's raw status and its status filter reads it in SQL with these lists (`StatusSql` in data/library), so the filter and the
 * parser must name the same texts; a test holds them to it. [MangaStatus.Unknown] is every text not listed here, and no text at all.
 */
public object StatusNames {
    private val known: Map<MangaStatus, List<String>> =
        mapOf(
            MangaStatus.Ongoing to listOf("ONGOING"),
            MangaStatus.Completed to listOf("COMPLETED", "COMPLETE", "FINISHED"),
            MangaStatus.Hiatus to listOf("HIATUS", "ON HIATUS"),
            MangaStatus.Cancelled to listOf("CANCELLED", "CANCELED", "DROPPED"),
        )

    /** The upper case raw texts that mean [status]. Empty for [MangaStatus.Unknown]. */
    public fun rawNames(status: MangaStatus): List<String> = known[status].orEmpty()

    /** Every text that means some status other than unknown. */
    public val allKnown: List<String> = known.values.flatten()
}
