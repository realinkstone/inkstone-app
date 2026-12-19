package moe.boundless.desktop.ui.browse

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.Tip
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.kmp.ui.theme.panel

private val CELL_WIDTH = 38.dp
private val CELL_HEIGHT = 32.dp
private val SLIDER_WIDTH = 112.dp

private fun BrowseViewMode.icon(): ImageVector =
    when (this) {
        BrowseViewMode.Comfortable -> Icons.Outlined.GridView
        BrowseViewMode.Compact -> Icons.Outlined.Apps
        BrowseViewMode.Rows -> Icons.AutoMirrored.Outlined.ViewList
        BrowseViewMode.Covers -> Icons.Outlined.Image
    }

/**
 * The layout switch of a catalog: four icons in a capsule with a lit indicator that glides to the chosen one, and for the cover
 * layouts a slider for how large the covers are. [onChange] gets the new setting and whether to write it down now (a slider being
 * dragged does not, until it lets go).
 */
@Composable
internal fun ViewModeBar(
    setting: BrowseViewSetting,
    titles: Int,
    onChange: (BrowseViewSetting, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (titles > 0) FitLabel(BrowseText.titleCount(titles), style = theme.typography.style(TextRole.Meta))
        if (!setting.mode.isRows) {
            Tip(BrowseText.DENSITY) {
                Slider(
                    value = setting.density,
                    onValueChange = { onChange(setting.copy(density = it), false) },
                    onValueChangeFinished = { onChange(setting, true) },
                    valueRange = BrowseViewRules.MIN_DENSITY..BrowseViewRules.MAX_DENSITY,
                    modifier = Modifier.width(SLIDER_WIDTH).height(CELL_HEIGHT).semantics { contentDescription = BrowseText.DENSITY },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = theme.accent.tint,
                            activeTrackColor = theme.accent.tint,
                            inactiveTrackColor = theme.text.copy(alpha = 0.16f),
                        ),
                )
            }
        }
        Modes(setting.mode) { onChange(setting.copy(mode = it), true) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modes(
    chosen: BrowseViewMode,
    onChoose: (BrowseViewMode) -> Unit,
) {
    val theme = MaterialTheme.panel
    val index = BrowseViewMode.entries.indexOf(chosen)
    val x by animateDpAsState(CELL_WIDTH * index, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium), label = "modeGlide")
    Box(
        Modifier
            .clip(CircleShape)
            .background(theme.text.copy(alpha = 0.08f))
            .semantics { contentDescription = BrowseText.VIEW_MODES },
    ) {
        Box(
            Modifier
                .offset { IntOffset(x.roundToPx(), 0) }
                .size(CELL_WIDTH, CELL_HEIGHT)
                .padding(2.dp)
                .clip(CircleShape)
                .background(theme.accent.tint.copy(alpha = 0.9f)),
        )
        Row(Modifier.selectableGroup()) {
            for (mode in BrowseViewMode.entries) {
                key(mode) {
                    Tip(mode.label) {
                        Box(
                            Modifier
                                .size(CELL_WIDTH, CELL_HEIGHT)
                                .clip(CircleShape)
                                .selectable(selected = mode == chosen, role = Role.RadioButton, onClick = { onChoose(mode) })
                                .semantics { contentDescription = mode.label },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                mode.icon(),
                                null,
                                Modifier.size(18.dp),
                                tint = if (mode == chosen) androidx.compose.ui.graphics.Color.White else theme.text,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * What narrows the catalog right now, as chips that each take their own filter off: the search in force and every genre chosen. Nothing
 * shows while nothing narrows it, and Clear all empties them in one go.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppliedFilters(
    state: SourceBrowseUiState,
    send: (SourceBrowseEvent) -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chips = appliedChips(state)
    if (chips.isEmpty()) return
    FlowRow(
        modifier.fillMaxWidth().semantics { contentDescription = BrowseText.FILTER_CHIPS },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        for (chip in chips) {
            key(chip.key) {
                RemovableChip(chip.label) {
                    when (chip) {
                        is AppliedChip.Query -> {
                            onClearSearch()
                        }

                        is AppliedChip.Tag -> {
                            send(
                                if (chip.leftOut) SourceBrowseEvent.ExcludeTag(chip.id) else SourceBrowseEvent.ToggleTag(chip.id),
                            )
                        }
                    }
                }
            }
        }
        if (chips.size > 1) {
            moe.boundless.desktop.ui.TextAction(BrowseText.CLEAR_ALL, {
                onClearSearch()
                send(SourceBrowseEvent.ClearTags)
            })
        }
    }
}

/** One thing that narrows the catalog, by what it says and what taking it off does. */
internal sealed interface AppliedChip {
    val key: String
    val label: String

    data class Query(
        val text: String,
    ) : AppliedChip {
        override val key get() = "query"
        override val label get() = BrowseText.searchChip(text)
    }

    data class Tag(
        val id: String,
        override val label: String,
        /** The tag is left out, not chosen. */
        val leftOut: Boolean = false,
    ) : AppliedChip {
        override val key get() = if (leftOut) "left:$id" else "tag:$id"
    }
}

/** The chips for a state: the search first, then the genres in the order they were chosen, named from the list the source gave. */
internal fun appliedChips(state: SourceBrowseUiState): List<AppliedChip> =
    buildList {
        if (state.query.isNotBlank()) add(AppliedChip.Query(state.query.trim()))
        for (id in state.tags.selectedIds) {
            add(
                AppliedChip.Tag(
                    id,
                    state.tags.available
                        .firstOrNull { it.id == id }
                        ?.label ?: id,
                ),
            )
        }
        for (id in state.tags.excludedIds) {
            val name =
                state.tags.available
                    .firstOrNull { it.id == id }
                    ?.label ?: id
            add(AppliedChip.Tag(id, BrowseText.leftOutChip(name), leftOut = true))
        }
    }

@Composable
internal fun RemovableChip(
    label: String,
    onRemove: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val shape = CircleShape
    Row(
        Modifier
            .clip(shape)
            .background(theme.accent.tint.copy(alpha = 0.16f))
            .tactile(onRemove, shape)
            .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FitLabel(label, Modifier.weight(1f, fill = false), style = theme.typography.style(TextRole.Meta).copy(color = theme.text))
        Icon(Icons.Outlined.Close, "Remove $label", Modifier.size(14.dp), tint = theme.textMuted)
    }
}
