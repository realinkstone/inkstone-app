package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind

/** The four corners of a cover a chip can sit in. Left and right follow the reading direction, so they are start and end. */
internal enum class ChipCorner(
    val isTop: Boolean,
) {
    TopStart(true),
    TopEnd(true),
    BottomStart(false),
    BottomEnd(false),
}

/**
 * Where each chip of a cover sits. The badges the viewer can place go where they put them (Card Badges), else where the default
 * table puts them; the selection check rides the top end and the progress text the bottom start, which are not badges and have no
 * setting. Pure.
 */
internal object CornerPlan {
    /** The corner of the stack for the corner the settings name. */
    fun cornerOf(corner: PosterBadgeCorner): ChipCorner =
        when (corner) {
            PosterBadgeCorner.TopLeft -> ChipCorner.TopStart
            PosterBadgeCorner.TopRight -> ChipCorner.TopEnd
            PosterBadgeCorner.BottomLeft -> ChipCorner.BottomStart
            PosterBadgeCorner.BottomRight -> ChipCorner.BottomEnd
        }

    /** The corner [kind] sits in under [badges]. */
    fun cornerOf(
        kind: PosterBadgeKind,
        badges: LibraryBadges,
    ): ChipCorner = cornerOf(badges.cornerOf(kind))

    /** Whether any of [kinds] sits in a bottom corner under [badges], which decides how high a progress ring rides. */
    fun hasBottomChips(
        kinds: Collection<PosterBadgeKind>,
        badges: LibraryBadges,
    ): Boolean = kinds.any { !cornerOf(it, badges).isTop }

    /** The check circle of selection mode. */
    val selection: ChipCorner = ChipCorner.TopEnd

    /** The progress text. */
    val readout: ChipCorner = ChipCorner.BottomStart

    /** The height of the thin progress bar along the foot of a cover. */
    const val THIN_BAR_DP: Float = 3f

    /**
     * How far the bottom corners ride up so they clear what lies along the foot of the cover: the thin progress bar, and on a compact
     * cover the band its title takes ([bandDp], measured by the cell).
     */
    fun bottomLiftDp(
        hasProgressBar: Boolean,
        bandDp: Float = 0f,
    ): Float = (if (hasProgressBar) THIN_BAR_DP else 0f) + bandDp
}
