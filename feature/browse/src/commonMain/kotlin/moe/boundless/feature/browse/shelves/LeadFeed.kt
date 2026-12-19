package moe.boundless.feature.browse.shelves

import moe.boundless.core.model.SourceFeed
import moe.boundless.data.sources.catalog.CatalogFeeds

/**
 * The feed a source leads with on the Search tab before anything is typed (the Flutter `leadFeedOf`): a pinned feed, then Trending,
 * Popular, Hot or Top, then the first that is not a list of the latest titles. The rule lives in [CatalogFeeds].
 */
internal object LeadFeed {
    /** The feed to show, or null for a source that declares no feed at all. */
    fun pick(
        declared: List<SourceFeed>,
        pinnedIds: List<String>,
    ): SourceFeed? = CatalogFeeds.lead(declared, pinnedIds)
}
