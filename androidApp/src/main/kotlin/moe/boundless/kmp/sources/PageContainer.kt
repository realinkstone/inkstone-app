package moe.boundless.kmp.sources

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import moe.boundless.kmp.ui.panel.pageBackground
import moe.boundless.kmp.ui.theme.panel

/** The `Scaffold` color of a page that sits in a [moe.boundless.kmp.ui.panel.PageBackdrop]: clear where the ambient field shows. */
@Composable
internal fun pageContainer(): Color = if (MaterialTheme.panel.ambient) Color.Transparent else pageBackground()
