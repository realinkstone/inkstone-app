package moe.boundless.feature.search.fanout

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.ratingFloor

/**
 * What the content rules do to a title: the rules with the floor a source's rating override puts on all its titles. Used with the
 * browse rules for the results and with the Library's rules for the suggestions. The decision is [ContentRules.actionFor], the
 * one place every screen resolves a title through.
 */
internal class SearchGate(
    private val rules: ContentRules,
    private val floors: Map<String, ContentRating>,
) {
    /** What the rules do to a title of source [sourceId] that declared [rating] and carries [tags]. */
    fun actionOf(
        sourceId: String,
        rating: ContentRating?,
        tags: List<String> = emptyList(),
    ): ContentAction = rules.actionFor(rating, floors[sourceId], tags)

    private val outcomes: List<ContentAction> = ContentRating.entries.map(rules::actionForRating)

    /**
     * Whether this gate gives every title the action [other] does. A setting that changes none of them (the catalog's "show
     * restricted sources") then costs no redraw of the cards.
     */
    fun decidesLike(other: SearchGate?): Boolean =
        other != null && outcomes == other.outcomes && floors == other.floors &&
            rules.parental.blockedKeywords == other.rules.parental.blockedKeywords

    /** Builds gates. */
    companion object {
        /** The gate of [rules] over the floors of the [installed] sources. A source with no floor, or not installed, has none. */
        fun of(
            rules: ContentRules,
            installed: List<InstalledSource>,
        ): SearchGate {
            val floors = HashMap<String, ContentRating>()
            for (source in installed) {
                val floor = source.ratingFloor() ?: continue
                floors[source.id] = floor
            }
            return SearchGate(rules, floors)
        }
    }
}
