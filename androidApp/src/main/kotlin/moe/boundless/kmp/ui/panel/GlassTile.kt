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
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.GlassKind
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * One tile of painted glass (frost 4): a settings group, a note, a history card. [strong] is the stronger accent wash and
 * [accent] an explicit one. The content is clipped to the tile and carries its own padding. In Normal it is a flat bordered
 * tile, and on another glass surface it is etched.
 */
@Composable
internal fun GlassTile(
    modifier: Modifier = Modifier,
    radius: PanelRadius = PanelRadius.Tile,
    accent: AccentPalette? = null,
    strong: Boolean = false,
    padding: PaddingValues = PaddingValues(),
    content: @Composable BoxScope.() -> Unit,
) = GlassBox(GlassKind.Tile, radius, modifier, padding, accent = accent, strong = strong, content = content)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun GlassTilePreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        GlassTile(modifier = Modifier.padding(24.dp), padding = PaddingValues(16.dp)) {
            Text("A glass tile", color = theme.text)
        }
    }

@Preview(name = "Strong, all six looks", showBackground = true)
@Composable
private fun GlassTileStrongPreview() =
    PreviewLooks {
        val theme = MaterialTheme.panel
        GlassTile(modifier = Modifier.padding(24.dp), strong = true, padding = PaddingValues(16.dp)) {
            Text("A strong tile", color = theme.text)
        }
    }
