package moe.boundless.feature.history.grouping

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.raisedContentRating
import moe.boundless.core.model.ratingFloor
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.model.security.SafetySurface

/**
 * The content rules of the History surface (design section 10): the Library's rules over the floors of the installed sources. A
 * title is judged by [ContentRules.actionFor] with the rating stored on the record shown for it and the floor of its installed
 * source, if any. A record with no rating, an imported one or one a reader wrote without knowing it, is judged by the floors alone.
 *
 * Two gates that decide alike are equal, so a change of the installed list that moves no decision (a pinned source, a new
 * version) costs no regrouping.
 */
internal data class HistoryGate(
    /** Already swapped to the Library surface's actions with `forLibrary`. */
    val rules: ContentRules,
    /** Source id to the rating its override puts on all its titles. A source with no floor, or not installed, is absent. */
    private val floors: Map<String, ContentRating>,
    /** Source Safety: the History and Continue level hides a title by its rating, whatever the content rules say. */
    private val lens: SafetyLens = SafetyLens.Plain,
) {
    /**
     * What the rules do to a title of source [sourceId] whose shown record has [rating]. Pass the title's [mangaId] so a rating the
     * reader raised this one title to counts with the floor of its source.
     */
    fun actionOf(
        sourceId: String,
        rating: ContentRating?,
        mangaId: String? = null,
    ): ContentAction =
        if (lens.hides(SafetySurface.HistoryAndContinue, sourceId, rating, mangaId = mangaId)) {
            ContentAction.Hide
        } else {
            val own = mangaId?.let { rules.titleFloor(SeriesRef(sourceId, it)) }
            rules.actionFor(rating, raisedContentRating(floors[sourceId], own))
        }

    /** Builds the gate. */
    companion object {
        /** The gate of [libraryRules] over the [installed] sources. */
        fun of(
            libraryRules: ContentRules,
            installed: List<InstalledSource>,
        ): HistoryGate {
            val floors = HashMap<String, ContentRating>()
            for (source in installed) {
                val floor = source.ratingFloor() ?: continue
                floors[source.id] = floor
            }
            return HistoryGate(libraryRules, floors, SafetyLens.of(libraryRules, installed))
        }
    }
}
