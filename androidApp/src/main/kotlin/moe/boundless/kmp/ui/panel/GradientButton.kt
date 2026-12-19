package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the primary button. Pure, so a test pins them. */
internal object GradientButtons {
    /** A disabled button shows its label and icon at half strength, in either look. */
    const val DISABLED_CONTENT_ALPHA = 0.5f

    /** A disabled Normal button fades its whole gradient to this. */
    const val DISABLED_FLAT_VISIBILITY = 0.5f

    /** The side of the icon in a button. */
    const val ICON_DP = 18

    /** The gap between the icon and the label. */
    const val ICON_GAP_DP = 8

    /** The alpha of the dark halo behind light ink on glass. */
    const val HALO_ALPHA = 0.35f

    /** The blur of that halo. */
    const val HALO_BLUR = 6f

    /** How visible the fill is: Liquid Glass dims through its own visibility (0.45), Normal fades the gradient (0.5). */
    fun fillVisibility(
        liquidGlass: Boolean,
        enabled: Boolean,
    ): Float =
        when {
            enabled -> 1f
            liquidGlass -> GlassFills.DISABLED_VISIBILITY
            else -> DISABLED_FLAT_VISIBILITY
        }

    /** The alpha of the label and icon. */
    fun contentAlpha(enabled: Boolean): Float = if (enabled) 1f else DISABLED_CONTENT_ALPHA

    /** A dark halo helps light ink on glass and only light ink. */
    fun needsHalo(
        liquidGlass: Boolean,
        ink: Int,
    ): Boolean = liquidGlass && Argb.luminance(ink) > 0.5
}

/**
 * The accent button with a slot for its content: Normal is the accent gradient, Liquid Glass is painted glass washed with the
 * accent. [content] gets the ink to draw with, already at the strength of [enabled]. A disabled button ignores taps and fades its
 * fill through the fill's own colors, never an alpha layer. The touch target is at least 48 dp. Use [GradientButton] for a label
 * and an icon; use this for richer content such as a title over a subtitle.
 */
@Composable
internal fun GradientButtonSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: AccentPalette? = null,
    contentPadding: PaddingValues = Dimens.buttonPadding,
    content: @Composable RowScope.(ink: Color) -> Unit,
) {
    val theme = MaterialTheme.panel
    val ink = remember(theme, accent) { Color(GlassFills.ink(theme.look, accent)) }
    val contentInk = remember(ink, enabled) { ink.copy(alpha = ink.alpha * GradientButtons.contentAlpha(enabled)) }
    Row(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .glassFill(
                    theme = theme,
                    radius = PanelRadius.Button,
                    accent = accent,
                    visibility = GradientButtons.fillVisibility(theme.isGlass, enabled),
                ).clip(theme.shapes.button)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(contentPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content(contentInk)
    }
}

/**
 * The primary button: [label] in the button type, an optional [icon] before it, on the accent fill of the look. Disabled dims and
 * ignores taps.
 */
@Composable
internal fun GradientButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: AccentPalette? = null,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    GradientButtonSurface(onClick = onClick, modifier = modifier, enabled = enabled, accent = accent) { ink ->
        val style =
            remember(theme, ink) {
                val halo = GradientButtons.needsHalo(theme.isGlass, ink.toArgb())
                theme.typography.style(TextRole.Ui).copy(color = ink, shadow = if (halo) haloShadow() else null)
            }
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(GradientButtons.ICON_DP.dp))
            Spacer(Modifier.width(GradientButtons.ICON_GAP_DP.dp))
        }
        Text(label, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}

private fun haloShadow(): Shadow =
    Shadow(color = Color.Black.copy(alpha = GradientButtons.HALO_ALPHA), blurRadius = GradientButtons.HALO_BLUR)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun GradientButtonPreview() =
    PreviewLooks {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            GradientButton(label = "Continue reading", onClick = {}, icon = Icons.Filled.PlayArrow)
            GradientButton(label = "Disabled", onClick = {}, enabled = false)
        }
    }
