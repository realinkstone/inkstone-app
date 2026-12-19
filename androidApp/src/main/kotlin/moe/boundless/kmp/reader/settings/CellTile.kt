package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MonoLabel

private val TileHeight = 92.dp
private val TileShape = RoundedCornerShape(10.dp)

/** One area of the grid: what a tap does and, for a comic, what a hold does. A screen reader gets one sentence for the tile. */
@Composable
internal fun CellTile(
    cell: GridCell,
    kind: ReadingSettingsKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val area = stringResource(SettingsStrings.of(cell.area))
    val tap = stringResource(SettingsStrings.of(cell.tap, kind))
    val long = stringResource(SettingsStrings.of(cell.longTap, kind))
    val withLongTap = GridRules.hasLongTap(kind)
    val description =
        if (withLongTap) {
            stringResource(R.string.reader_settings_ui_grid_cell_comics, area, tap, long)
        } else {
            stringResource(R.string.reader_settings_ui_grid_cell_novels, area, tap)
        }
    Surface(
        modifier =
            modifier
                .heightIn(min = TileHeight)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = description }
                .tag(ReaderSettingsTags.gridCell(cell.area)),
        shape = TileShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = Dimens.spaceS),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = tap,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (withLongTap) {
                Text(
                    text = stringResource(R.string.reader_settings_ui_grid_hold, long),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The sheet one cell opens: the tap and, for a comic, the long tap. Picking sends [ReadingSettingsEvent.SetTapGridCell] with the other
 * half as it is, and the sheet stays open so both can be set.
 */
@Composable
internal fun CellSheet(
    cell: GridCell,
    kind: ReadingSettingsKind,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    MintHost {
        MintSheet(
            onDismiss = onDismiss,
            modifier = Modifier.tag(ReaderSettingsTags.CELL_SHEET),
            title = stringResource(SettingsStrings.of(cell.area)),
            animate = !rememberReduceMotion(),
        ) {
            ActionGroup(
                title = stringResource(R.string.reader_settings_ui_grid_group_tap),
                kind = kind,
                selected = cell.tap,
                tagOf = ReaderSettingsTags::cellTap,
                onPick = { onEvent(GridRules.setCell(kind, cell, tap = it)) },
            )
            if (GridRules.hasLongTap(kind)) {
                ActionGroup(
                    title = stringResource(R.string.reader_settings_ui_grid_group_long_tap),
                    kind = kind,
                    selected = cell.longTap,
                    tagOf = ReaderSettingsTags::cellLongTap,
                    onPick = { onEvent(GridRules.setCell(kind, cell, longTap = it)) },
                )
            }
        }
    }
}

@Composable
private fun ActionGroup(
    title: String,
    kind: ReadingSettingsKind,
    selected: TapGridAction,
    tagOf: (TapGridAction) -> String,
    onPick: (TapGridAction) -> Unit,
) {
    MonoLabel(title, Modifier.padding(top = 18.dp, bottom = 4.dp).semantics { heading() })
    for (action in TapGridAction.entries) {
        key(action) {
            MintOptionRow(
                text = stringResource(SettingsStrings.of(action, kind)),
                chosen = action == selected,
                onChoose = { onPick(action) },
                modifier = Modifier.tag(tagOf(action)),
            )
        }
    }
}
