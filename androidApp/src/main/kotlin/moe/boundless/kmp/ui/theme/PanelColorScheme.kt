package moe.boundless.kmp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.StatusTones

/**
 * The M3 [ColorScheme] of a look, by the table of design 4.1. Pure, so a test can compare every role. The page and cards come
 * from the surface tokens, the accent from the palette (Mono already flipped by the surface), and the container tints are the
 * accent over `surfaceSolid` so a selected chip or a nav indicator reads as the accent without a second palette.
 */
internal object PanelColorScheme {
    /** Tint of the primary container over `surfaceSolid`. */
    const val PRIMARY_CONTAINER_ALPHA: Double = 0.22

    /** Tint of the secondary container (nav indicator, chips) over `surfaceSolid`. */
    const val SECONDARY_CONTAINER_ALPHA: Double = 0.14

    /** How far the lowest container sits from `surfaceSolid` toward the page. */
    const val LOWEST_TOWARD_BACKGROUND: Double = 0.5

    /** Text over `surfaceSolid` for the high container. */
    const val HIGH_TEXT_ALPHA: Double = 0.04

    /** Text over `surfaceSolid` for the highest container. */
    const val HIGHEST_TEXT_ALPHA: Double = 0.08

    /**
     * The scheme of [look]. It starts from the stock dark or light scheme so the roles the table does not name (the fixed accent
     * colors) stay defined, then sets every role the table names.
     */
    fun of(look: ResolvedLook): ColorScheme {
        val s = look.surface
        val accent = look.accent
        val tint = accent.tint
        val tertiary = accent.accent.last()
        val danger = StatusTones.DANGER_RED
        val highest = Argb.blend(Argb.withAlpha(s.text, HIGHEST_TEXT_ALPHA), s.surfaceSolid)
        val ink = AccentPalettes.accentInk(tint, s)
        val base = if (look.dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = Color(tint),
            onPrimary = Color(AccentPalettes.inkOn(tint, accent.onAccent)),
            primaryContainer = Color(over(tint, PRIMARY_CONTAINER_ALPHA, s.surfaceSolid)),
            onPrimaryContainer = Color(ink),
            inversePrimary = Color(accent.forSurface(!look.dark).tint),
            secondary = Color(accent.accent.first()),
            onSecondary = Color(AccentPalettes.inkOn(accent.accent.first(), accent.onAccent)),
            secondaryContainer = Color(over(tint, SECONDARY_CONTAINER_ALPHA, s.surfaceSolid)),
            onSecondaryContainer = Color(ink),
            tertiary = Color(tertiary),
            onTertiary = Color(Argb.moreLegible(tertiary, Argb.WHITE, AccentPalettes.darkInk)),
            tertiaryContainer = Color(over(tertiary, PRIMARY_CONTAINER_ALPHA, s.surfaceSolid)),
            onTertiaryContainer = Color(AccentPalettes.accentInk(tertiary, s)),
            background = Color(s.background),
            onBackground = Color(s.text),
            surface = Color(s.background),
            onSurface = Color(s.text),
            surfaceVariant = Color(highest),
            onSurfaceVariant = Color(s.textMuted),
            surfaceTint = Color(tint),
            inverseSurface = Color(s.text),
            inverseOnSurface = Color(s.background),
            error = Color(danger),
            onError = Color(Argb.moreLegible(danger, Argb.WHITE, AccentPalettes.darkInk)),
            errorContainer = Color(over(danger, PRIMARY_CONTAINER_ALPHA, s.surfaceSolid)),
            onErrorContainer = Color(AccentPalettes.accentInk(danger, s)),
            outline = Color(Argb.blend(s.borderStrong, s.background)),
            outlineVariant = Color(Argb.blend(s.border, s.background)),
            scrim = Color(Argb.BLACK),
            surfaceBright = Color(highest),
            surfaceDim = Color(s.background),
            surfaceContainerLowest = Color(Argb.lerp(s.surfaceSolid, s.background, LOWEST_TOWARD_BACKGROUND)),
            surfaceContainerLow = Color(s.surfaceSolid),
            surfaceContainer = Color(s.surfaceSolid),
            surfaceContainerHigh = Color(Argb.blend(Argb.withAlpha(s.text, HIGH_TEXT_ALPHA), s.surfaceSolid)),
            surfaceContainerHighest = Color(highest),
        )
    }

    private fun over(
        color: Int,
        alpha: Double,
        ground: Int,
    ): Int = Argb.blend(Argb.withAlpha(color, alpha), ground)
}
