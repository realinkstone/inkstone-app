package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.ShadowSpec
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/** The look of a bar that floats over the page, and of the lens that marks the part in front. Pure, so a test reads it. */
internal object FloatingCapsules {
    /** The density of the glass wash, high so the page never reads through the bar. */
    const val FROST = 16.0

    private val shadow = ShadowSpec(color = Argb.withAlpha(Argb.BLACK, 0.45), dx = 0.0, dy = 8.0, blur = 22.0, spread = -12.0)

    /**
     * The capsule [heightDp] tall in [look]: painted glass over a solid base in Liquid Glass, the card color and a hairline in
     * Normal. Always a true capsule, as on iPhone, so the lens inside it runs concentric.
     */
    fun spec(
        look: ResolvedLook,
        heightDp: Float,
    ): PanelSurfaceSpec =
        GlassFills
            .spec(look, PanelRadius.Pill, neutral = true, frost = FROST)
            .copy(radiusDp = heightDp / 2f, shadow = shadow, fill = look.surface.surfaceSolid)

    /** The lens under the part in front: the selection glass in Liquid Glass, the accent gradient in Normal, always a capsule. */
    fun lens(
        look: ResolvedLook,
        heightDp: Float,
    ): PanelSurfaceSpec =
        if (look.isGlass) {
            SurfaceRecipes.selection(radiusDp = heightDp / 2f, accent = look.accent)
        } else {
            SurfaceRecipes.accentGradient(look, PanelRadius.Pill, look.accent).copy(radiusDp = heightDp / 2f)
        }

    /**
     * The ink on the lens: the ink of the Normal gradient, and on glass whichever of white and the dark ink reads better on the
     * middle of the selection gradient, so a pale accent from a light cover never gets white words.
     */
    fun lensInk(look: ResolvedLook): Int = GlassFills.selectionInk(look)
}

/** A capsule of glass [heightDp] tall that floats over the page: the main tab bar and the dock of a title's page draw on it. */
@Composable
internal fun FloatingCapsule(
    heightDp: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val theme = MaterialTheme.panel
    val spec = remember(theme, heightDp) { FloatingCapsules.spec(theme.look, heightDp) }
    Box(modifier = modifier.height(heightDp.dp).panelSurface(spec).clip(CircleShape), content = content)
}
