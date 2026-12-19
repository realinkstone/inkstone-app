package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.GlassKind
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The recipes of a compact fill and the ink that reads on it. Pure. */
internal object GlassFills {
    /** The disabled fade of a glass fill, applied through its visibility. */
    const val DISABLED_VISIBILITY = 0.45f

    /**
     * The spec of a fill in [look]. Liquid Glass is painted glass of frost 3 washed with the accent (or quietly, when [neutral]);
     * Normal is the accent gradient, or the card color and a hairline for [neutral]. [visibility] scales every alpha.
     */
    fun spec(
        look: ResolvedLook,
        radius: PanelRadius,
        accent: AccentPalette? = null,
        neutral: Boolean = false,
        oval: Boolean = false,
        frost: Double = GlassKind.Fill.frost,
        dim: Double = 0.0,
        visibility: Double = 1.0,
    ): PanelSurfaceSpec =
        when {
            look.isGlass -> {
                SurfaceRecipes.glass(
                    look = look,
                    kind = GlassKind.Fill,
                    radius = radius,
                    accent = if (neutral) null else accent,
                    neutral = neutral,
                    frost = frost,
                    dim = dim,
                    visibility = visibility,
                    oval = oval,
                )
            }

            neutral -> {
                SurfaceRecipes.quietFlat(look, radius, visibility, oval)
            }

            else -> {
                SurfaceRecipes.accentGradient(look, radius, accent, visibility, oval)
            }
        }

    /**
     * The ink for content on an accent fill in [look]: the glass ink of design 3.8 on glass, `onAccent` flat, and with high
     * contrast whichever of white and the near black reads better.
     */
    fun ink(
        look: ResolvedLook,
        accent: AccentPalette? = null,
    ): Int =
        AccentPalettes.accentFillInk(
            accent = accent ?: look.accent,
            glass = look.isGlass,
            painted = true,
            over = look.surface.background,
            highContrast = look.highContrast,
        )

    /**
     * The ink on a selected thumb or lens in [look]: on glass whichever of white and the dark ink reads better on the middle of the
     * selection gradient (the tint to the last accent stop), so a pale accent never gets white words; [ink] on the Normal gradient.
     */
    fun selectionInk(
        look: ResolvedLook,
        accent: AccentPalette? = null,
    ): Int {
        val palette = accent ?: look.accent
        if (!look.isGlass) return ink(look, palette)
        return Argb.moreLegible(Argb.lerp(palette.tint, palette.accent.last(), 0.5), Argb.WHITE, AccentPalettes.darkInk)
    }
}

/**
 * A compact fill for buttons, pills and badges: no content of its own, sized by the element it modifies. With [neutral] it is the
 * quiet variant for an idle pill next to an active one; [oval] ignores [radius] for a circle. [visibility] (0 to 1) fades the fill
 * and its wash by scaling their colors, never a layer. [dim] darkens for white labels over bright art; [frost] raises the fill's
 * density for chrome over busy art. In Normal it draws the accent gradient, or the card color and a hairline when [neutral].
 */
internal fun Modifier.glassFill(
    theme: PanelTheme,
    radius: PanelRadius,
    accent: AccentPalette? = null,
    neutral: Boolean = false,
    oval: Boolean = false,
    frost: Double = GlassKind.Fill.frost,
    dim: Double = 0.0,
    visibility: Float = 1f,
): Modifier =
    panelSurface(
        GlassFills.spec(theme.look, radius, accent, neutral, oval, frost, dim, visibility.toDouble()),
    )

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun GlassFillPreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        val ink = remember(theme) { Color(GlassFills.ink(theme.look)) }
        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            Box(Modifier.glassFill(theme, PanelRadius.Pill).padding(Dimens.chipPadding)) { Text("Accent", color = ink) }
            Box(Modifier.glassFill(theme, PanelRadius.Pill, neutral = true).padding(Dimens.chipPadding)) {
                Text("Neutral", color = theme.textMuted)
            }
            val faded = Modifier.glassFill(theme, PanelRadius.Button, visibility = GlassFills.DISABLED_VISIBILITY)
            Box(faded.padding(Dimens.chipPadding)) { Text("Faded", color = ink) }
        }
    }
