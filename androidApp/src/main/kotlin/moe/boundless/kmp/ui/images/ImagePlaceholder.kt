package moe.boundless.kmp.ui.images

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter

/**
 * The neutral picture behind every cover and icon: while it loads, when it failed and when there is none. A flat surface
 * color, not an icon, so a grid of failed covers does not shout and a loading one does not flicker.
 */
@Composable
internal fun rememberImagePlaceholder(): Painter {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    return remember(color) { ColorPainter(color) }
}

/** The same placeholder as a box, for a preview and for a reference with no picture at all. */
@Composable
internal fun ImagePlaceholderBox(modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest))
}
