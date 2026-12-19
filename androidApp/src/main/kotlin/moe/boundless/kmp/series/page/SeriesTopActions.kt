package moe.boundless.kmp.series.page

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.kmp.R
import moe.boundless.kmp.series.SeriesTags
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks

private val BusySize = 19.dp

/**
 * The library controls of the top bar (design section 5.4): the heart that saves or removes the title and the overflow menu, each
 * on its scrim disc. [onToggleLibrary] is the heart's tap, [onMenuAction] a pick of the menu. Each part shows by its own model.
 */
@Composable
internal fun SeriesTopActions(
    heart: HeartModel,
    menu: SeriesMenuModel,
    onToggleLibrary: () -> Unit,
    onMenuAction: (SeriesMenuAction) -> Unit,
) {
    if (heart.visible) LibraryHeart(heart = heart, onToggle = onToggleLibrary)
    if (menu.visible) OverflowMenu(menu = menu, onAction = onMenuAction)
}

/** The heart: filled while the title is saved, progress while a save or a removal runs, and a second tap is not possible then. */
@Composable
private fun LibraryHeart(
    heart: HeartModel,
    onToggle: () -> Unit,
) {
    val description = stringResource(heart.descriptionRes)
    ScrimToggleButton(
        checked = heart.checked,
        onCheckedChange = { onToggle() },
        enabled = heart.enabled,
        modifier = Modifier.tag(SeriesTags.HEART).semantics { contentDescription = description },
    ) { ink ->
        if (heart.busy) {
            AppSpinner(modifier = Modifier.size(BusySize), strokeWidth = 2.dp, color = ink)
        } else {
            Icon(
                imageVector = if (heart.checked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(NavRecipes.GLYPH_DP.dp),
            )
        }
    }
}

@Composable
private fun OverflowMenu(
    menu: SeriesMenuModel,
    onAction: (SeriesMenuAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        ScrimMoreButton(onClick = { open = true }, modifier = Modifier.tag(SeriesTags.MORE))
        PanelDropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.tag(SeriesTags.MENU)) {
            for (action in SeriesMenuAction.entries) {
                key(action) {
                    DropdownMenuItem(
                        text = { Text(stringResource(action.labelRes)) },
                        enabled = menu.enabled(action),
                        onClick = {
                            open = false
                            onAction(action)
                        },
                        modifier = Modifier.tag(action.tag),
                    )
                }
            }
            menu.onShare?.let { share ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.community_share_action)) },
                    onClick = {
                        open = false
                        share()
                    },
                    modifier = Modifier.tag(SeriesTags.MENU_SHARE),
                )
            }
        }
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SeriesTopActionsPreview() =
    PreviewLooks {
        Row {
            SeriesTopActions(
                heart = heartModel(SeriesPhase.Ready, SeriesLibraryState(inLibrary = true)),
                menu = SeriesMenuModel(visible = true, categoriesEnabled = true, bulkEnabled = true),
                onToggleLibrary = {},
                onMenuAction = {},
            )
        }
    }

@Preview(name = "Busy, all six looks", showBackground = true)
@Composable
private fun SeriesTopActionsBusyPreview() =
    PreviewLooks {
        Row {
            SeriesTopActions(
                heart = heartModel(SeriesPhase.Ready, SeriesLibraryState(inLibrary = false, isBusy = true)),
                menu = SeriesMenuModel(visible = true, categoriesEnabled = false, bulkEnabled = true),
                onToggleLibrary = {},
                onMenuAction = {},
            )
        }
    }
