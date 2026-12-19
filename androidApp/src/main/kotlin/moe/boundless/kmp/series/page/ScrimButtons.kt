package moe.boundless.kmp.series.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.panel.GlassFills
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The 44 dp disc a toolbar glyph sits on over the backdrop: a black scrim in Normal, painted glass in Liquid Glass. */
@Composable
private fun ScrimDisc(
    modifier: Modifier = Modifier,
    content: @Composable (ink: Color) -> Unit,
) {
    val theme = MaterialTheme.panel
    // Over a light page, where the top of the picture is eased to the page color, the glyph is the page ink. On a dark page it is the
    // ink of an accent glass fill, and on the dark scrim of Normal the accent lifted to 7:1.
    val ink =
        remember(theme) {
            when {
                !theme.isDark -> theme.text
                theme.isGlass -> Color(GlassFills.ink(theme.look))
                else -> Color(NavRecipes.glyphInk(theme.look.accent.tint))
            }
        }
    val scrim = remember { Color(NavRecipes.scrim()) }
    val disc =
        if (theme.isGlass) {
            Modifier.glassFill(theme = theme, radius = PanelRadius.Pill, oval = true)
        } else {
            Modifier.background(scrim, CircleShape)
        }
    Box(modifier = modifier.size(NavRecipes.BUTTON_DP.dp).then(disc), contentAlignment = Alignment.Center) { content(ink) }
}

/** A native icon button, 48 dp to touch, drawn as a [NavRecipes.BUTTON_DP] disc with its glyph in the accent lifted to 7:1. */
@Composable
internal fun ScrimIconButton(
    icon: ImageVector,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = onClick, modifier = modifier) {
        ScrimDisc { ink ->
            Icon(icon, contentDescription = description, tint = ink, modifier = Modifier.size(NavRecipes.GLYPH_DP.dp))
        }
    }
}

/** The same disc as a toggle, for the heart. [content] draws the glyph or a busy mark in the ink it is given. */
@Composable
internal fun ScrimToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable (ink: Color) -> Unit,
) {
    IconToggleButton(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled, modifier = modifier) {
        ScrimDisc(content = content)
    }
}

/** The back button of the page. */
@Composable
internal fun ScrimBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ScrimIconButton(
        icon = Icons.AutoMirrored.Outlined.ArrowBack,
        description = stringResource(R.string.series_back),
        onClick = onClick,
        modifier = modifier,
    )
}

/** The overflow button. */
@Composable
internal fun ScrimMoreButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ScrimIconButton(
        icon = Icons.Outlined.MoreVert,
        description = stringResource(R.string.series_more),
        onClick = onClick,
        modifier = modifier,
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun ScrimButtonsPreview() =
    PreviewLooks {
        Row {
            ScrimBackButton(onClick = {})
            ScrimMoreButton(onClick = {})
        }
    }
