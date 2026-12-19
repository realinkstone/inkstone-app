package moe.boundless.feature.library.screen

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.ratingFloor
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface

/**
 * The content rules of the Library surface as one cheap lookup (design section 10). The decision is
 * `ContentRules.actionFor(declared, floor)` where the floor is the rating the reader's override puts on the title's installed
 * source, or the rating the reader raised that one title to, whichever ranks higher. A rating or a floor takes one of four values (none or one of the three ratings), so the whole rule is a table of
 * sixteen answers, built once, and a row costs two lookups. A title whose source is not installed has no floor.
 *
 * Two gates that decide alike are equal, so a setting or an installed list change that moves no decision costs no refresh.
 */
internal class LibraryGate private constructor(
    private val actions: Array<ContentAction>,
    /** Source id to floor slot, only for sources that have a floor: every other source reads as slot 0. */
    private val floors: Map<String, Int>,
    /** Library key to the slot of the rating the reader raised that one title to, only for the titles that have one. */
    private val titleFloors: Map<String, Int>,
    /** The Parental Controls keywords, which hide a title by its genres whatever its rating says. */
    private val keywords: ParentalSettings,
    /** Source Safety: the Library hide, the hidden sources and what each surface hides. Display only, never a block on opening. */
    private val lens: SafetyLens,
) {
    /** True when some title can be hidden. When none can, the page is asked with the shared all visible rule. */
    val hidesAnything: Boolean = actions.any { it == ContentAction.Hide } || keywords.blockedKeywords.isNotEmpty() || lens.canHide(null)

    /** What the rules do to [row]. */
    fun actionOf(row: LibraryRow): ContentAction =
        if (keywords.blocks(row.genres)) {
            ContentAction.Hide
        } else {
            actions[floorSlot(row) * SLOTS + slot(row.contentRating)]
        }

    // The source's floor and the one the reader gave the title: whichever ranks higher raises the rating.
    private fun floorSlot(row: LibraryRow): Int {
        val source = floors[row.series.sourceId] ?: 0
        if (titleFloors.isEmpty()) return source
        return maxOf(source, titleFloors[row.key] ?: 0)
    }

    /** Whether Source Safety removes [row] from the Library: a hidden source, or Hide Mature or Unrestricted Titles. The title can still be opened. */
    fun hiddenFromShelf(row: LibraryRow): Boolean =
        lens.hidesFromLibrary(row.series.sourceId, row.contentRating, row.genres, row.series.mangaId)

    /** The rule a page is asked with. It is [LibraryVisibility.All] itself when nothing can be hidden, which the page reads. */
    val visibility: LibraryVisibility =
        if (hidesAnything) LibraryVisibility { actionOf(it) != ContentAction.Hide && !hiddenFromShelf(it) } else LibraryVisibility.All

    /**
     * [visibility] for a page that is also one of the outward surfaces of Source Safety, such as the Updates feed: it hides what the
     * Library hides and what [surface] hides. Null is the Library itself.
     */
    fun visibilityFor(surface: SafetySurface?): LibraryVisibility =
        if (surface == null || !lens.canHide(surface)) {
            visibility
        } else {
            LibraryVisibility { row ->
                actionOf(row) != ContentAction.Hide && !hiddenFromShelf(row) &&
                    !lens.hides(surface, row.series.sourceId, row.contentRating, row.genres, row.series.mangaId)
            }
        }

    override fun equals(other: Any?): Boolean =
        other is LibraryGate && actions.contentEquals(other.actions) && floors == other.floors && titleFloors == other.titleFloors &&
            keywords == other.keywords && lens == other.lens

    override fun hashCode(): Int =
        (
            ((actions.contentHashCode() * HASH_PRIME + floors.hashCode()) * HASH_PRIME + titleFloors.hashCode()) * HASH_PRIME +
                keywords.hashCode()
        ) * HASH_PRIME + lens.hashCode()

    /** Builds the gates. */
    companion object {
        private const val SLOTS = 4
        private const val HASH_PRIME = 31
        private val ratings: List<ContentRating?> = listOf(null) + ContentRating.entries

        private fun slot(rating: ContentRating?): Int = if (rating == null) 0 else rating.ordinal + 1

        /** The gate of [rules] (already swapped to the Library surface's actions) over the [installed] sources. */
        fun of(
            rules: ContentRules,
            installed: List<InstalledSource>,
        ): LibraryGate {
            val actions = Array(SLOTS * SLOTS) { index -> rules.actionFor(ratings[index % SLOTS], ratings[index / SLOTS]) }
            val floors = HashMap<String, Int>()
            for (source in installed) {
                val floor = source.ratingFloor() ?: continue
                floors[source.id] = slot(floor)
            }
            val titleFloors = rules.titleRatings.mapValues { slot(it.value) }
            return LibraryGate(actions, floors, titleFloors, rules.parental, SafetyLens.of(rules, installed))
        }
    }
}
