package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/**
 * A dropdown menu in the app's own look, in place of Material's with the same slots: the card color, the tile radius and the
 * theme's hairline, so a menu never shows stock Material against the surfaces around it.
 */
@Composable
internal fun PanelDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = PopupProperties(focusable = true),
    content: @Composable ColumnScope.() -> Unit,
) {
    val theme = MaterialTheme.panel
    DropdownMenu(
        expanded = expanded && !LocalAppLocked.current,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        scrollState = scrollState,
        properties = properties,
        shape = theme.shapes.of(PanelRadius.Tile),
        containerColor = theme.surfaceSolid,
        tonalElevation = 0.dp,
        shadowElevation = MENU_SHADOW_DP.dp,
        border = BorderStroke(1.dp, theme.border),
        content = content,
    )
}

private const val MENU_SHADOW_DP = 8
