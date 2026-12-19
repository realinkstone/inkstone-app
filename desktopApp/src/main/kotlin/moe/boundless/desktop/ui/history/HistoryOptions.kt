package moe.boundless.desktop.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.TextAction
import moe.boundless.desktop.ui.common.ColumnScrollbar
import moe.boundless.desktop.ui.common.DialogHost
import moe.boundless.desktop.ui.interactive
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.kmp.ui.panel.FilterPill
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel

/** What the dialog keeps for its title, its padding and the gaps between its blocks, so the list under it takes the rest of the height. */
private val DIALOG_CHROME = 160.dp
private val MIN_LIST = 160.dp
private val DIALOG_WIDTH = 560.dp

/**
 * The sort and filter dialog: the five orders, Group by date, and the facets that narrow the list for this visit (Library, Downloaded,
 * Type and the source pills). Every control sends its event at once and the list behind the dialog follows. A pill that would keep
 * nothing is left out unless it is on, and Reset drops the facets and keeps the search. [maxHeight] is the room the window gives it;
 * the list scrolls past it.
 */
@Composable
internal fun HistoryOptionsDialog(
    state: HistoryUiState,
    send: (HistoryEvent) -> Unit,
    maxHeight: Dp,
    onDismiss: () -> Unit,
) {
    val theme = MaterialTheme.panel
    DialogHost(onDismiss, maxWidth = DIALOG_WIDTH) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                HistoryText.SHEET_TITLE,
                Modifier.weight(1f).semantics { heading() },
                style = theme.typography.style(TextRole.Title),
            )
            if (SheetRules.canReset(state.filters)) {
                TextAction(HistoryText.SHEET_RESET, { SheetRules.resetEvents(state.filters).forEach(send) })
            }
            TextAction(HistoryText.SHEET_DONE, onDismiss)
        }
        Spacer(Modifier.height(8.dp))
        OptionsList(state, send, Modifier.heightIn(max = (maxHeight - DIALOG_CHROME).coerceAtLeast(MIN_LIST)))
    }
}

@Composable
private fun OptionsList(
    state: HistoryUiState,
    send: (HistoryEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    Box(modifier) {
        Column(
            Modifier.verticalScroll(scroll).padding(end = Dimens.spaceM),
            verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
        ) {
            Eyebrow(HistoryText.SHEET_SORT_BY)
            SortGroup(state.sortOrder, state.groupByDate, state.openDownloadedWhenOffline, send)
            PillSection(HistoryText.SHEET_LIBRARY, SheetRules.libraryPills(state.filters, state.facetCounts), send)
            PillSection(HistoryText.SHEET_TYPE, SheetRules.typePills(state.filters, state.facetCounts), send)
            SourceSection(state, send)
            Spacer(Modifier.height(Dimens.spaceS))
        }
        ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

/** The orders and Group by date in one group: a row for each order, then the switch with its supporting line. */
@Composable
private fun SortGroup(
    current: HistorySortOrder,
    groupByDate: Boolean,
    openDownloadedWhenOffline: Boolean,
    send: (HistoryEvent) -> Unit,
) {
    SettingsGroup {
        Column(Modifier.selectableGroup()) {
            for (order in SheetRules.orders) {
                key(order) {
                    val chosen = order == current
                    SettingsRow(
                        label = HistoryText.order(order),
                        modifier =
                            Modifier
                                .interactive({ send(HistoryEvent.SetSortOrder(order)) }, RectangleShape, role = Role.RadioButton)
                                .semantics { selected = chosen },
                        trailing = {
                            if (chosen) {
                                Icon(
                                    Icons.Outlined.Check,
                                    HistoryText.SHEET_CHOSEN,
                                    tint = MaterialTheme.panel.accent.tint,
                                )
                            }
                        },
                    )
                }
            }
        }
        SettingsSwitchRow(
            label = HistoryText.SHEET_GROUP_BY_DATE,
            checked = groupByDate,
            onCheckedChange = { send(HistoryEvent.SetGroupByDate(it)) },
            subtitle = SheetRules.groupSupporting(groupByDate),
        )
        SettingsSwitchRow(
            label = HistoryText.SHEET_OPEN_OFFLINE,
            checked = openDownloadedWhenOffline,
            onCheckedChange = { send(HistoryEvent.SetOpenDownloadedWhenOffline(it)) },
            modifier = Modifier.testTag(HistoryText.SHEET_OPEN_OFFLINE_TAG),
            subtitle = HistoryText.SHEET_OPEN_OFFLINE_NOTE,
            isLast = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PillSection(
    title: String,
    pills: List<PillSpec>,
    send: (HistoryEvent) -> Unit,
) {
    if (pills.isEmpty()) return
    Eyebrow(title, Modifier.padding(top = Dimens.spaceS))
    FlowRow(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Dimens.chipGap),
        verticalArrangement = Arrangement.spacedBy(Dimens.chipGap),
    ) {
        for (pill in pills) {
            key(pill.key) { FilterPill(HistoryText.pill(pill.label, pill.count), pill.selected, { send(pill.event) }) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceSection(
    state: HistoryUiState,
    send: (HistoryEvent) -> Unit,
) {
    if (!SheetRules.showsSources(state.sourcePills, state.filters)) return
    var showAll by remember { mutableStateOf(false) }
    Eyebrow(HistoryText.SHEET_SOURCES, Modifier.padding(top = Dimens.spaceS))
    FlowRow(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Dimens.chipGap),
        verticalArrangement = Arrangement.spacedBy(Dimens.chipGap),
    ) {
        for (pill in SheetRules.sourcesShown(state.sourcePills, state.filters, showAll)) {
            key(pill.sourceId) {
                FilterPill(
                    HistoryText.pill(pill.label, pill.titleCount),
                    pill.sourceId in state.filters.sourceIds,
                    { send(HistoryEvent.ToggleSource(pill.sourceId)) },
                )
            }
        }
    }
    if (SheetRules.hasMoreSources(state.sourcePills)) {
        TextAction(
            if (showAll) HistoryText.SHEET_SHOW_FEWER else HistoryText.showAllSources(state.sourcePills.size),
            { showAll = !showAll },
        )
    }
}
