package moe.boundless.desktop.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.kmp.ui.theme.panel

private const val INITIAL_ALPHA = 0.12f
private const val CORNER_PER_SIDE = 8f / 30f

/** The icon of a source, or its first letter on a quiet square while it has none or has not arrived. */
@Composable
internal fun SourceMark(
    name: String,
    icon: ImageRef?,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
) {
    val theme = MaterialTheme.panel
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * CORNER_PER_SIDE)).background(theme.text.copy(alpha = INITIAL_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        if (icon == null) {
            Text(
                name.take(1).uppercase(),
                style = theme.typography.style(TextRole.RowLabel).copy(color = theme.textMuted),
                maxLines = 1, // text-fit: ok one initial letter in a mark of fixed size
            )
        } else {
            RemoteImage(icon, Modifier.fillMaxSize(), name)
        }
    }
}
