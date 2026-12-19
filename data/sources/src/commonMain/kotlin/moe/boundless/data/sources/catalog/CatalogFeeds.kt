package moe.boundless.data.sources.catalog

import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchQuery

/** Which of a source's feeds feeds the catalogue: the latest feed, the lead feed and the order a crawl walks them in. */
public object CatalogFeeds {
    private val latestStems = listOf("latest", "recent", "updat", "new")
    private val trending = listOf("trending")
    private val popular = listOf("popular", "hot", "top")
    private val listing = listOf("all", "a-z", "az", "directory", "list", "catalog", "browse", "library", "everything")

    /** The feed that lists a source's newest updates, or null when it declares none of that name. */
    public fun latest(feeds: List<SourceFeed>): SourceFeed? =
        latestStems.firstNotNullOfOrNull { stem -> feeds.firstOrNull { "${it.id} ${it.name}".lowercase().contains(stem) } }

    /**
     * The feed a source leads with on the Search tab before anything is typed. A feed the reader pinned always wins. Otherwise
     * Trending, then Popular, Hot or Top, then the first feed that is not a list of the latest or new titles, because a source's
     * own latest updates feed is thin and says little about the source, and last of all the first feed it declares.
     */
    public fun lead(
        declared: List<SourceFeed>,
        pinnedIds: List<String>,
    ): SourceFeed? {
        val feeds = declared.distinctBy { it.id }
        if (feeds.isEmpty()) return null
        pinnedIds.firstNotNullOfOrNull { id -> feeds.firstOrNull { it.id == id } }?.let { return it }
        feeds.firstOrNull { it.looksLike(trending) }?.let { return it }
        feeds.firstOrNull { it.looksLike(popular) }?.let { return it }
        return feeds.firstOrNull { !it.looksLike(latestStems) } ?: feeds.first()
    }

    /**
     * The feeds in the order a crawl pages through them: one that looks like a full listing first, since it holds the most, then the
     * latest feed, then the lead feed, then the rest. A source that declares no feed has the one implicit feed.
     */
    public fun crawlOrder(
        declared: List<SourceFeed>,
        pinnedIds: List<String>,
    ): List<SourceFeed> {
        val feeds = declared.distinctBy { it.id }
        if (feeds.isEmpty()) return listOf(SourceFeed(SourceSearchQuery.DEFAULT_FEED, SourceSearchQuery.DEFAULT_FEED))
        val first = feeds.filter { it.looksLike(listing) }
        return (first + listOfNotNull(latest(feeds), lead(feeds, pinnedIds)) + feeds).distinctBy { it.id }
    }

    private fun SourceFeed.looksLike(stems: List<String>): Boolean {
        val words = "$id $name".lowercase()
        return stems.any { it in words }
    }
}
