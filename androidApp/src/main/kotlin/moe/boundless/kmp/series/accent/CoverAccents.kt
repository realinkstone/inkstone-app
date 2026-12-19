package moe.boundless.kmp.series.accent

import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.ResolvedLook

/** The pure rules of the page accent. */
internal object CoverAccents {
    /** The look the page draws with: [look] with [accent] in place of the app's, adjusted for the surface like any accent. */
    fun lookWith(
        look: ResolvedLook,
        accent: AccentPalette,
    ): ResolvedLook = look.copy(accent = accent.forSurface(look.dark))

    /**
     * Whether a cover may lend its colors to the page. A cover the content rules hide stays out of it, so a hidden picture does
     * not tint the page it is hidden on.
     */
    fun mayLend(coverHidden: Boolean): Boolean = !coverHidden
}
