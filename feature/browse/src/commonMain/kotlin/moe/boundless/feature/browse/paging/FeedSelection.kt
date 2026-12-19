package moe.boundless.feature.browse.paging

import moe.boundless.core.model.SourceFeed
import moe.boundless.feature.browse.FeedChip

/**
 * The feeds a source declares, which of them the reader pinned and which one is chosen. The chips are the declared feeds with
 * the pinned ones first. The first chip is chosen when the feeds are read, so a pinned feed opens first, and a pin that
 * changes later reorders the chips and keeps the choice.
 */
internal class FeedSelection {
    private var declared: List<SourceFeed> = emptyList()
    private var pinnedIds: List<String> = emptyList()

    /** The chips in order. Empty for a source that declares no feed. */
    var chips: List<FeedChip> = emptyList()
        private set

    /** The id of the chosen feed, or null before the feeds are read and for a source that declares none. */
    var selectedId: String? = null
        private set

    /** Whether the source declares [feedId]. */
    fun declares(feedId: String): Boolean = declared.any { it.id == feedId }

    /** Reads the feeds of the source. A choice that is still declared is kept, else the first chip is chosen. */
    fun declare(feeds: List<SourceFeed>) {
        declared = feeds
        chips = feedChips(declared, pinnedIds)
        selectedId = selectedId?.takeIf { id -> chips.any { it.id == id } } ?: chips.firstOrNull()?.id
    }

    /** Takes the pinned ids of the source and reorders the chips. The choice stays. */
    fun pin(ids: List<String>) {
        if (ids == pinnedIds) return
        pinnedIds = ids
        chips = feedChips(declared, pinnedIds)
    }

    /** Chooses [feedId], which the caller has checked the source declares. */
    fun select(feedId: String) {
        selectedId = feedId
    }
}
