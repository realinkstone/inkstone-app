package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.GlassKind
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * A surface of one glass [kind] that reads the look and where it sits, and draws the right thing itself: painted glass over the
 * page, an etched panel on a glass surface, the Normal surface in Normal ([elevatedFlat] gives that one the card shadow). Its
 * content sees [GlassPlacement.Surface] while it is glass.
 */
@Composable
internal fun GlassBox(
    kind: GlassKind,
    radius: PanelRadius,
    modifier: Modifier,
    padding: PaddingValues,
    accent: AccentPalette? = null,
    strong: Boolean = false,
    elevatedFlat: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val theme = MaterialTheme.panel
    val material = currentSurfaceMaterial()
    val spec =
        remember(theme, material, kind, radius, accent, strong, elevatedFlat) {
            when (material) {
                SurfaceMaterial.Flat -> {
                    if (elevatedFlat) {
                        SurfaceRecipes.card(theme.look, radius, elevated = true)
                    } else {
                        SurfaceRecipes.flat(theme.look, radius)
                    }
                }

                SurfaceMaterial.Etched -> {
                    SurfaceRecipes.etched(theme.look, radius)
                }

                SurfaceMaterial.Glass -> {
                    SurfaceRecipes.glass(theme.look, kind, radius, accent = accent, strong = strong)
                }
            }
        }
    SurfaceBox(
        spec = spec,
        radius = radius,
        modifier = modifier,
        padding = padding,
        providesSurface = material == SurfaceMaterial.Glass,
        onClick = onClick,
        onClickLabel = onClickLabel,
        content = content,
    )
}

/**
 * A card of painted glass (frost 6). Pass [accent] for a strongly branded card; leave it null for a quiet wash of the look's
 * accent. [radius] is the Normal radius; Liquid Glass takes its own. In Normal it is a flat bordered card, and on another glass
 * surface it is etched.
 */
@Composable
internal fun GlassSurface(
    modifier: Modifier = Modifier,
    accent: AccentPalette? = null,
    radius: PanelRadius = PanelRadius.Card,
    padding: PaddingValues = PaddingValues(Dimens.panelCardPadding),
    content: @Composable BoxScope.() -> Unit,
) = GlassBox(GlassKind.Surface, radius, modifier, padding, accent = accent, content = content)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun GlassSurfacePreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        GlassSurface(modifier = Modifier.padding(24.dp)) { Text("A glass card", color = theme.text) }
    }

@Preview(name = "Branded, all six looks", showBackground = true)
@Composable
private fun GlassSurfaceBrandedPreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        GlassSurface(modifier = Modifier.padding(24.dp), accent = AccentPalettes.nova) {
            Text("A branded card", color = theme.text)
        }
    }
