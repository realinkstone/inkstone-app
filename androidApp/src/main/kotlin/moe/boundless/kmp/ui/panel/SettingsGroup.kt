package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks

/** The numbers of a group of settings rows. */
internal object SettingsGroups {
    /** The group's corner radius: the tile radius, 26 in Liquid Glass. */
    val radius: PanelRadius = PanelRadius.Tile
}

/**
 * The card a run of [SettingsRow]s sits in: in Normal a tile with a 1 dp border and 1 dp dividers, in Liquid Glass one painted
 * glass surface with the rows etched into it and 0.5 dp dividers inset past the icon mark. Rows carry no card of their own, so a
 * group is one shape however long it is. On a glass surface it draws etched, never glass in glass. Give the last row `isLast`.
 */
@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        radius = SettingsGroups.radius,
        padding = PaddingValues(),
    ) {
        Column(content = content)
    }
}

/**
 * A group of [count] rows built by index, each told whether it is the last, so a screen with conditional rows never counts them
 * itself. [row] runs in the group's column.
 */
@Composable
internal fun SettingsGroup(
    count: Int,
    modifier: Modifier = Modifier,
    row: @Composable ColumnScope.(index: Int, isLast: Boolean) -> Unit,
) {
    SettingsGroup(modifier = modifier) {
        for (index in 0 until count) row(index, index == count - 1)
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SettingsGroupPreview() =
    PreviewLooks {
        SettingsGroup(count = 2, modifier = Modifier.padding(24.dp)) { index, isLast ->
            SettingsRow(
                label = if (index == 0) "Appearance" else "Library updates",
                icon = if (index == 0) Icons.Outlined.Palette else Icons.Outlined.Notifications,
                iconColor = Color(if (index == 0) 0xFF4B3AED else 0xFFD62828),
                onClick = {},
                isLast = isLast,
            )
        }
    }
