package moe.boundless.desktop.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.kmp.ui.theme.panel

private const val DISC_ALPHA = 0.18f

/** A round picture of a person, or the first letter of their name on the accent while there is no picture. */
@Composable
internal fun AvatarDisc(
    url: String?,
    initial: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val panel = MaterialTheme.panel
    val frame = modifier.size(size).clip(CircleShape)
    if (url.isNullOrBlank()) {
        Box(frame.background(panel.accentInk.copy(alpha = DISC_ALPHA)), contentAlignment = Alignment.Center) {
            Text(initial, style = panel.typography.style(TextRole.Title))
        }
    } else {
        RemoteImage(ImageRef(url = url), frame)
    }
}
