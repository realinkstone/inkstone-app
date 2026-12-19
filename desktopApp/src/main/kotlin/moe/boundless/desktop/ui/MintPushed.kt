package moe.boundless.desktop.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shell.LocalReduceMotion

/** A shared Mint screen drawn as a page pushed over the tabs: [content] gets the padding and whether to animate (off under Reduce Motion). */
@Composable
internal fun MintPushed(content: @Composable (PaddingValues, Boolean) -> Unit) {
    val animate = !LocalReduceMotion.current
    MintHost { content(PaddingValues(top = 28.dp, bottom = 16.dp), animate) }
}
