package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** Whether the app's own backdrop is already behind this subtree, so a page adds none. */
internal val LocalBackdropBehind = staticCompositionLocalOf { false }

/** The rules of a page backdrop. Pure, so a test pins them. */
internal object PageBackdrops {
    /** A page gets its own field only in a look with an ambient backdrop and with none already behind it. */
    fun shows(
        look: ResolvedLook,
        behind: Boolean,
    ): Boolean = look.ambient && !behind

    /** The color a page paints: clear where the app's backdrop shows through, the page color on a page of its own. */
    fun pageColor(
        look: ResolvedLook,
        behind: Boolean,
    ): Color = if (behind) Color.Transparent else Color(look.surface.background)
}

/**
 * Marks [content] as drawn over the app's own backdrop, like a settings detail pane. A page inside it lets that backdrop show
 * through instead of painting a page color and a field of its own.
 */
@Composable
internal fun BackdropBehind(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBackdropBehind provides true, content = content)
}

/** A page `Scaffold` color: clear where the app's backdrop is behind the page, the page color on a page of its own. */
@Composable
internal fun pageBackground(): Color = PageBackdrops.pageColor(MaterialTheme.panel.look, LocalBackdropBehind.current)

/**
 * Puts the ambient field behind [content] in Liquid Glass and does nothing in Normal, for pushed screens whose own scaffold would
 * leave painted glass on a flat color. It adds nothing where the app's backdrop is already behind the page.
 */
@Composable
internal fun PageBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val show = PageBackdrops.shows(MaterialTheme.panel.look, LocalBackdropBehind.current)
    Box(modifier) {
        if (show) AmbientBackdrop(Modifier.matchParentSize())
        content()
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PageBackdropPreview() =
    PreviewLooks {
        PageBackdrop(Modifier.fillMaxWidth().height(240.dp)) {
            GlassSurface(modifier = Modifier.padding(24.dp)) { Text("On a page", color = MaterialTheme.panel.text) }
        }
    }
