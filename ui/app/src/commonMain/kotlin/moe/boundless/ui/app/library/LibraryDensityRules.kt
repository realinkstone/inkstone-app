package moe.boundless.ui.app.library

import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.core.model.library.LibraryGridDensity

/** How wide a cover may be for each density (design section 5.1). The tablet line is the one the shared grid rule draws. */
internal object LibraryDensityRules {
    /** The widest a compact cover gets, on a phone and on a tablet. */
    const val COMPACT_TILE_DP: Double = 100.0

    /** The widest a large cover gets on a phone. */
    const val LARGE_PHONE_TILE_DP: Double = 200.0

    /** The widest a large cover gets from the tablet width on. */
    const val LARGE_TABLET_TILE_DP: Double = 220.0

    /** The maximum tile width in dp for [density] in a window [windowWidthDp] wide. Medium is the shared rule: 130, and 180 from 600. */
    fun maxTileWidthDp(
        density: LibraryGridDensity,
        windowWidthDp: Double,
    ): Double =
        when (density) {
            LibraryGridDensity.Compact -> {
                COMPACT_TILE_DP
            }

            LibraryGridDensity.Medium -> {
                AdaptiveGrid.maxTileWidth(windowWidthDp)
            }

            LibraryGridDensity.Large -> {
                if (windowWidthDp >= AdaptiveGrid.TABLET_MIN_WIDTH) LARGE_TABLET_TILE_DP else LARGE_PHONE_TILE_DP
            }
        }
}
