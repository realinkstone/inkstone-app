package moe.boundless.feature.browse.paging

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules

/**
 * What the content rules do to the titles of one source: the reader's rules with the floor the source's rating override puts
 * on every title (`InstalledSource.ratingFloor`). The decision is [ContentRules.actionFor], the one place every screen
 * resolves a title through.
 */
internal class TitleGate(
    private val rules: ContentRules,
    private val floor: ContentRating?,
    /** Lower case tag labels the reader left out of this browse: a title that lists one is hidden. */
    private val leftOut: Set<String> = emptySet(),
) {
    /** This gate with another set of tags left out. */
    fun leaving(labels: Set<String>): TitleGate = TitleGate(rules, floor, labels)

    /** The action for a title that declared [rating], or none, and carries [tags]. */
    fun actionFor(
        rating: ContentRating?,
        tags: List<String> = emptyList(),
    ): ContentAction =
        if (leftOut.isNotEmpty() && tags.any { it.lowercase() in leftOut }) {
            ContentAction.Hide
        } else {
            rules.actionFor(rating, floor, tags)
        }

    /**
     * The Parental Controls keywords the gate applies. The outcomes above cannot tell two blocklists apart, since a title with no
     * tags matches none, so a pager draws its cards again when these change as well.
     */
    val keywords: List<String> = rules.parental.blockedKeywords + leftOut

    /**
     * What this gate does to a title with no rating and to one of each rating. Two gates with the same outcomes give the
     * same cards, so a setting that changes none of them (the catalog's "show restricted sources") costs no rebuild.
     */
    val outcomes: List<ContentAction> = OUTCOME_RATINGS.map(::actionFor)

    private companion object {
        val OUTCOME_RATINGS: List<ContentRating?> = listOf(null) + ContentRating.entries
    }
}
