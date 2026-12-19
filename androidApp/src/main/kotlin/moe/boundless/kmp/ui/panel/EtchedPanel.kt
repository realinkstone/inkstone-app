package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** Where a kit surface sits relative to glass. */
internal enum class GlassPlacement {
    /** Over the page: free to be glass of its own. */
    None,

    /** Already on a glass surface: draw as content, never glass in glass (design 4.3, rule 2). */
    Surface,
}

/** How a kit surface draws, decided by the look and by where it sits. */
internal enum class SurfaceMaterial {
    /** Normal: solid fill and hairline. */
    Flat,

    /** Liquid Glass over the page: painted glass. */
    Glass,

    /** Liquid Glass on a glass surface: a faint fill and a hairline. */
    Etched,
}

/** The placement rule. Pure, so a test pins it. */
internal object GlassPlacements {
    /** Flat in Normal; in Liquid Glass painted glass over the page and etched on a surface. */
    fun material(
        look: ResolvedLook,
        placement: GlassPlacement,
    ): SurfaceMaterial =
        when {
            !look.isGlass -> SurfaceMaterial.Flat
            placement == GlassPlacement.Surface -> SurfaceMaterial.Etched
            else -> SurfaceMaterial.Glass
        }
}

/** The nearest glass above, set by every glass surface for its content. */
internal val LocalGlassPlacement = staticCompositionLocalOf { GlassPlacement.None }

/** The material a surface drawn here takes in the theme in use. */
@Composable
internal fun currentSurfaceMaterial(): SurfaceMaterial = GlassPlacements.material(MaterialTheme.panel.look, LocalGlassPlacement.current)

/**
 * A panel drawn as content on glass: a faint fill of glass ink and a hairline at the radius of the look. It is what a card, tile
 * or group becomes inside a glass surface, so glass never holds glass. In Normal it is the same quiet panel at the Normal radius.
 */
@Composable
internal fun EtchedPanel(
    modifier: Modifier = Modifier,
    radius: PanelRadius = PanelRadius.Tile,
    padding: PaddingValues = PaddingValues(),
    content: @Composable BoxScope.() -> Unit,
) {
    val theme = MaterialTheme.panel
    val spec = remember(theme, radius) { SurfaceRecipes.etched(theme.look, radius) }
    SurfaceBox(spec = spec, radius = radius, modifier = modifier, padding = padding, content = content)
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun EtchedPanelPreview() =
    PreviewLooks {
        EtchedPanel(modifier = Modifier.padding(24.dp), padding = PaddingValues(16.dp)) {
            Text("Etched content", color = MaterialTheme.panel.text)
        }
    }
