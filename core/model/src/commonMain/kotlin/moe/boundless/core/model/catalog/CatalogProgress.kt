package moe.boundless.core.model.catalog

/** How far the background build of the merged catalogue has come. */
public data class CatalogProgress(
    /** Titles held, every source's copy counted. */
    val titles: Int = 0,
    /** Sources with nothing left to fetch for now, of [sourcesTotal]. */
    val sourcesDone: Int = 0,
    /** Enabled, unlocked sources the crawl reads. */
    val sourcesTotal: Int = 0,
    /** Whether pages are being fetched, or are due and waiting for a free turn. */
    val building: Boolean = false,
    /** Pages past the first that were fetched since the app started. */
    val deepPages: Int = 0,
)
