package moe.boundless.kmp.ui.panel

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.panel

/** The numbers of a tab that sits over a lens. */
internal object LensTabs {
    /** How long the ink takes to follow the lens. */
    const val INK_MS = 140

    /** The alpha of the page ink on a tab that is not in front, on glass. */
    const val IDLE_GLASS_ALPHA = 0.72f
}

/** The ink of a tab that is not in front: the muted ink in Normal, the page ink eased back on glass. */
internal fun lensIdleInk(theme: PanelTheme): Color =
    if (theme.isGlass) theme.text.copy(alpha = LensTabs.IDLE_GLASS_ALPHA) else theme.textMuted

/**
 * The face of a tab over a lens: its icon over its word. The ink eases to [selectedInk], the one that reads on the lens, while the
 * tab is in front, and back to the idle ink when it is not. The word is left out where [showLabel] is false.
 */
@Composable
internal fun LensTabFace(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    selectedInk: Color,
    showLabel: Boolean,
    iconSize: Dp,
    labelStyle: TextStyle,
    labelGap: Dp,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val ink by animateColorAsState(
        targetValue = if (selected) selectedInk else lensIdleInk(theme),
        animationSpec = tween(LensTabs.INK_MS),
        label = "lensTabInk",
    )
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(imageVector = icon, contentDescription = null, tint = ink, modifier = Modifier.size(iconSize))
        if (showLabel) {
            Text(
                text = label,
                modifier = Modifier.padding(top = labelGap),
                style = labelStyle.copy(color = ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
