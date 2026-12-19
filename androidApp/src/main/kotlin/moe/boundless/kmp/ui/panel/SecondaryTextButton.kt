package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.PanelType
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the secondary button (`secondary_text_button.dart`). Pure, so a test pins them. */
internal object SecondaryTextButtons {
    /** The padding of a button standing alone: 20 by 14. */
    val padding: PaddingValues = Dimens.buttonPadding

    /** The padding of a dense button beside other compact controls: 12 by 7. */
    val densePadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 7.dp)

    /** The icon side: 18, or 14 when dense. */
    fun iconDp(dense: Boolean): Int = if (dense) 14 else 18

    /** The gap between icon and label: 8, or 6 when dense. */
    fun gapDp(dense: Boolean): Int = if (dense) 6 else 8

    /** A dense label is the meta size, 13. */
    const val DENSE_SIZE = PanelType.META

    /** A disabled button fades label, icon and border to this. */
    const val DISABLED_ALPHA = 0.5f
}

/**
 * The outlined counterpart of [GradientButton]: the same shape, padding and label type, with a hairline border and a clear fill,
 * for an action that deserves a real button but is not the primary one on its screen. [color] replaces both the border and the
 * ink for a button on a surface that is not the theme's, such as the reader's. [dense] is the tighter, smaller variant that sits
 * inline beside other compact controls.
 */
@Composable
internal fun SecondaryTextButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    color: Color = Color.Unspecified,
    dense: Boolean = false,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val fade = if (enabled) 1f else SecondaryTextButtons.DISABLED_ALPHA
    val ink = (if (color.isSpecified) color else theme.text).let { it.copy(alpha = it.alpha * fade) }
    val borderColor = (if (color.isSpecified) color else theme.border).let { it.copy(alpha = it.alpha * fade) }
    // The look's button radius, the corner of every other button beside it.
    val shape = theme.shapes.button
    val style =
        remember(theme, ink, dense) {
            val base = theme.typography.style(TextRole.Ui).copy(color = ink)
            if (dense) base.copy(fontSize = SecondaryTextButtons.DENSE_SIZE.sp) else base
        }
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .border(Dimens.dividerFlat, borderColor, shape)
                .clip(shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(if (dense) SecondaryTextButtons.densePadding else SecondaryTextButtons.padding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(SecondaryTextButtons.iconDp(dense).dp))
            Spacer(Modifier.width(SecondaryTextButtons.gapDp(dense).dp))
        }
        Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SecondaryTextButtonPreview() =
    PreviewLooks {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            SecondaryTextButton(label = "Retry", onClick = {}, icon = Icons.Filled.Refresh)
            SecondaryTextButton(label = "Dense", onClick = {}, dense = true)
        }
    }
