package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.GlassKind
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * The Panel card (design 3.3). Normal draws a solid card color, a 1 dp hairline, the soft drop shadow and a lit 1 line inside the
 * top edge; Liquid Glass draws the same card as painted [GlassSurface] glass, and etched when it already sits on glass. It reads
 * the look itself, so a screen never branches on it. The shadow is a cached mask, drawn past the bounds like Flutter's.
 */
@Composable
internal fun PanelCard(
    modifier: Modifier = Modifier,
    radius: PanelRadius = PanelRadius.Card,
    padding: PaddingValues = PaddingValues(Dimens.panelCardPadding),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) = GlassBox(
    GlassKind.Surface,
    radius,
    modifier,
    padding,
    elevatedFlat = true,
    onClick = onClick,
    onClickLabel = onClickLabel,
    content = content,
)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PanelCardPreview() =
    PreviewLooks {
        PanelCard(modifier = Modifier.padding(24.dp)) { Text("A panel card", color = MaterialTheme.panel.text) }
    }

@Preview(name = "Card inside a card, all six looks", showBackground = true)
@Composable
private fun PanelCardNestedPreview() =
    PreviewLooks {
        PanelCard(modifier = Modifier.padding(24.dp)) {
            PanelCard(radius = PanelRadius.Tile) { Text("Etched in glass", color = MaterialTheme.panel.text) }
        }
    }
