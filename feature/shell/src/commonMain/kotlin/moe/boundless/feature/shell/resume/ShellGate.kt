package moe.boundless.feature.shell.resume

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.model.raisedContentRating
import moe.boundless.core.model.ratingFloor
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface

/**
 * The content rules of the Library surface as the shell applies them (design section 10): the Library's rules over the floors of
 * the installed sources. A title is judged by [ContentRules.actionFor] with the rating stored on its record or row and the floor
 * of its installed source, if any, so a title of a source that is gone is judged by its own rating alone.
 *
 * Two gates that decide alike are equal, so a change of the installed list that moves no decision costs no new build.
 */
internal data class ShellGate(
    /** Already swapped to the Library surface's actions with `forLibrary`. */
    val rules: ContentRules,
    /** Source id to the rating its override puts on all its titles. A source with no floor, or not installed, is absent. */
    private val floors: Map<String, ContentRating>,
    /** Source Safety: the History and Continue level, the Library hide and the hidden sources. */
    private val lens: SafetyLens = SafetyLens.Plain,
) {
    /**
     * What the rules do to a title of source [sourceId] whose record or row has [rating]. Pass the title's [mangaId] so a rating the
     * reader raised this one title to counts with the floor of its source.
     */
    fun actionOf(
        sourceId: String,
        rating: ContentRating?,
        mangaId: String? = null,
    ): ContentAction {
        val own = mangaId?.let { rules.titleFloor(SeriesRef(sourceId, it)) }
        return rules.actionFor(rating, raisedContentRating(floors[sourceId], own))
    }

    /** True when the rules hide the title of [record]. A blurred title is not hidden: the Flutter Continue button shows it. */
    fun hides(record: HistoryRecord): Boolean =
        actionOf(record.series.sourceId, record.contentRating, record.series.mangaId) == ContentAction.Hide ||
            lens.hides(SafetySurface.HistoryAndContinue, record.series.sourceId, record.contentRating, mangaId = record.series.mangaId)

    /** The rule a Library page is asked with. It is [LibraryVisibility.All] itself when no title can be hidden. */
    val visibility: LibraryVisibility =
        if (hidesSomething()) {
            LibraryVisibility { row ->
                !rules.parental.blocks(row.genres) &&
                    actionOf(row.series.sourceId, row.contentRating, row.series.mangaId) != ContentAction.Hide &&
                    !lens.hidesFromLibrary(row.series.sourceId, row.contentRating, row.genres, row.series.mangaId)
            }
        } else {
            LibraryVisibility.All
        }

    // A rating and a floor each take one of four values, so asking every pair settles whether any title can be hidden. Parental
    // Controls keywords hide by genre, which no pair of those can say, so any keyword at all counts.
    private fun hidesSomething(): Boolean {
        if (rules.parental.blockedKeywords.isNotEmpty() || lens.canHide(null)) return true
        val ratings = listOf<ContentRating?>(null) + ContentRating.entries
        val choices = listOf<ContentRating?>(null) + floors.values.toSet() + rules.titleRatings.values.toSet()
        return ratings.any { rating -> choices.any { floor -> rules.actionFor(rating, floor) == ContentAction.Hide } }
    }

    /** Builds the gates. */
    companion object {
        /** The gate of [libraryRules] (already swapped to the Library surface's actions) over the [installed] sources. */
        fun of(
            libraryRules: ContentRules,
            installed: List<InstalledSource>,
        ): ShellGate {
            val floors = HashMap<String, ContentRating>()
            for (source in installed) {
                val floor = source.ratingFloor() ?: continue
                floors[source.id] = floor
            }
            return ShellGate(libraryRules, floors, SafetyLens.of(libraryRules, installed))
        }

        /** The gate of a fresh install, for a store that has not answered: signed out, the stock Library actions, no floors. */
        val Stock: ShellGate = of(ContentRules().forLibrary(LibraryContentSettings()), emptyList())
    }
}
