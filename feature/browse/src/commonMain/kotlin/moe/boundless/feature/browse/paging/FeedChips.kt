package moe.boundless.feature.browse.paging

import moe.boundless.core.model.SourceFeed
import moe.boundless.feature.browse.FeedChip

/**
 * The chips of a source's feeds: the pinned ones first in the order the reader pinned them (most recent first), then the
 * rest in the order the source declared. A pinned id the source does not declare is ignored, and a feed id the source
 * repeats keeps its first entry only, because the chip row is a keyed list.
 */
internal fun feedChips(
    declared: List<SourceFeed>,
    pinnedIds: List<String>,
): List<FeedChip> {
    val feeds = declared.distinctBy { it.id }
    val byId = feeds.associateBy { it.id }
    val pinned = pinnedIds.distinct().mapNotNull { byId[it] }
    val pinnedSet = pinned.mapTo(HashSet()) { it.id }
    val rest = feeds.filter { it.id !in pinnedSet }
    return pinned.map { FeedChip(it.id, it.name, pinned = true) } + rest.map { FeedChip(it.id, it.name, pinned = false) }
}
