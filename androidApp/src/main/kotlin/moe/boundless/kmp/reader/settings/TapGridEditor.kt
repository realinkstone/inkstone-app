package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.kmp.R
import moe.boundless.kmp.sources.ReadableWidth
import moe.boundless.kmp.ui.panel.LocalAppLocked
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens

private const val NO_CELL: Int = -1

/**
 * The custom tap grid editor (design 5.6): a 3 by 3 picture of the reader where each area has its own tap and, for a comic, long tap.
 * It fills the window as a dialog. A tile opens the cell sheet; the overflow menu has Reset to Defaults (asks first, then
 * [ReadingSettingsEvent.ResetTapGrid]), Clear All ([ReadingSettingsEvent.ClearTapGrid]) and, for a novel grid in use, Use Preset
 * Layouts (asks first, then [ReadingSettingsEvent.UseTapPreset]). The grid shown is the holder's, so every edit is visible at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TapGridEditor(
    row: SettingRow.TapGrid,
    kind: ReadingSettingsKind,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onClose: () -> Unit,
) {
    var cellIndex by rememberSaveable { mutableStateOf(NO_CELL) }
    var asking by rememberSaveable { mutableStateOf<GridMenuItem?>(null) }
    val cells = remember(row.grid) { GridRules.cells(row.grid) }
    if (LocalAppLocked.current) return
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize().tag(ReaderSettingsTags.GRID_EDITOR), color = MaterialTheme.colorScheme.surface) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = stringResource(R.string.reader_settings_ui_grid_title),
                                modifier = Modifier.semantics { heading() },
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = onClose, modifier = Modifier.tag(ReaderSettingsTags.GRID_CLOSE)) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = stringResource(R.string.reader_settings_ui_close),
                                )
                            }
                        },
                        actions = {
                            GridMenu(
                                items = GridRules.menu(kind, row.custom),
                                onPick = { item ->
                                    if (SettingsStrings.confirmTitle(item) ==
                                        null
                                    ) {
                                        onEvent(ReadingSettingsEvent.ClearTapGrid)
                                    } else {
                                        asking = item
                                    }
                                },
                            )
                        },
                    )
                },
            ) { padding ->
                ReadableWidth(modifier = Modifier.padding(padding)) { pageModifier ->
                    Column(
                        modifier = pageModifier.verticalScroll(rememberScrollState()).padding(Dimens.spaceL),
                        verticalArrangement = Arrangement.spacedBy(Dimens.spaceM),
                    ) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
                            GridPicture(
                                cells = cells,
                                kind = kind,
                                onTapCell = { cellIndex = it.area.ordinal },
                                modifier = Modifier.padding(Dimens.spaceM),
                            )
                        }
                        Text(
                            text = stringResource(SettingsStrings.of(GridRules.caption(kind, row.custom))),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.tag(ReaderSettingsTags.GRID_CAPTION),
                        )
                    }
                }
            }
        }
    }
    cells.getOrNull(cellIndex)?.let { cell ->
        CellSheet(cell = cell, kind = kind, onEvent = onEvent, onDismiss = { cellIndex = NO_CELL })
    }
    asking?.let { item ->
        AskGridAlert(item = item, kind = kind, onEvent = onEvent, onDismiss = { asking = null })
    }
}

/** The overflow button and its menu. */
@Composable
private fun GridMenu(
    items: List<GridMenuItem>,
    onPick: (GridMenuItem) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.tag(ReaderSettingsTags.GRID_MORE)) {
            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.reader_settings_ui_grid_more))
        }
        PanelDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (item in items) {
                DropdownMenuItem(
                    text = { Text(stringResource(SettingsStrings.of(item))) },
                    onClick = {
                        open = false
                        onPick(item)
                    },
                    modifier = Modifier.tag(menuTag(item)),
                )
            }
        }
    }
}

private fun menuTag(item: GridMenuItem): String =
    when (item) {
        GridMenuItem.ResetToDefaults -> ReaderSettingsTags.GRID_RESET
        GridMenuItem.ClearAll -> ReaderSettingsTags.GRID_CLEAR
        GridMenuItem.UsePresets -> ReaderSettingsTags.GRID_PRESETS
    }

/** The alert that Reset to Defaults and Use Preset Layouts ask: confirming sends the matching event. */
@Composable
private fun AskGridAlert(
    item: GridMenuItem,
    kind: ReadingSettingsKind,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val title = SettingsStrings.confirmTitle(item)
    val message = SettingsStrings.confirmMessage(item, kind)
    val action = SettingsStrings.confirmAction(item)
    if (title == null || message == null || action == null) return
    ConfirmDialog(
        title = stringResource(title),
        message = stringResource(message),
        action = stringResource(action),
        onConfirm = {
            onEvent(if (item == GridMenuItem.UsePresets) ReadingSettingsEvent.UseTapPreset else ReadingSettingsEvent.ResetTapGrid)
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

/** The nine tiles in three rows. */
@Composable
private fun GridPicture(
    cells: List<GridCell>,
    kind: ReadingSettingsKind,
    onTapCell: (GridCell) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(cells) { GridRules.rows(cells) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
        for (rowCells in rows) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
                for (cell in rowCells) {
                    CellTile(cell = cell, kind = kind, onClick = { onTapCell(cell) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
