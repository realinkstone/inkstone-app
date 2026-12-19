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
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * Toned glass (frost 16) for custom floating menus: dense enough to read over any content, with a black or white tone layer on top
 * of the fill. Use it only for a pane over busy content. In Normal it is a lifted card at the same radius.
 */
@Composable
internal fun GlassPane(
    modifier: Modifier = Modifier,
    radius: PanelRadius = PanelRadius.Tile,
    padding: PaddingValues = PaddingValues(),
    content: @Composable BoxScope.() -> Unit,
) = GlassBox(GlassKind.Pane, radius, modifier, padding, elevatedFlat = true, content = content)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun GlassPanePreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        GlassPane(modifier = Modifier.padding(24.dp), padding = PaddingValues(16.dp)) {
            Text("A floating menu", color = theme.text)
        }
    }
