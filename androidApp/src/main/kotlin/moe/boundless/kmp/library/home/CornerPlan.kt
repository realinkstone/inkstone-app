package moe.boundless.kmp.library.home

import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.kmp.ui.panel.BadgeCorner
import moe.boundless.kmp.ui.panel.ProgressTracks
import moe.boundless.kmp.ui.panel.toStack

/**
 * Where each chip of a cover sits, handed to the shared corner stack. The badges the reader can place go where the reader put them
 * (Card Badges), else where the Flutter table puts them; the selection check rides the top end and the progress text the bottom
 * start, which are not badges and have no setting. Pure.
 */
internal object CornerPlan {
    /** The corner of the stack for the corner the settings name: left and right follow the reading direction. */
    fun cornerOf(corner: PosterBadgeCorner): BadgeCorner = corner.toStack()

    /** The corner [kind] sits in under [badges]. */
    fun cornerOf(
        kind: PosterBadgeKind,
        badges: LibraryBadges,
    ): BadgeCorner = cornerOf(badges.cornerOf(kind))

    /** Whether any of [kinds] sits in a bottom corner under [badges], which decides how high a progress ring rides. */
    fun hasBottomChips(
        kinds: Collection<PosterBadgeKind>,
        badges: LibraryBadges,
    ): Boolean = kinds.any { !cornerOf(it, badges).isTop }

    /** The check circle of selection mode. */
    val selection: BadgeCorner = BadgeCorner.TopEnd

    /** The progress text. */
    val readout: BadgeCorner = BadgeCorner.BottomStart

    /**
     * How far the bottom corners ride up so they clear what lies along the foot of the cover: the thin progress bar, and on a compact
     * cover the band its title takes ([bandDp], measured by the cell).
     */
    fun bottomLiftDp(
        hasProgressBar: Boolean,
        bandDp: Float = 0f,
    ): Float = (if (hasProgressBar) ProgressTracks.thinHeight.value else 0f) + bandDp
}
