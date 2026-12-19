package moe.boundless.desktop.ui.more

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.desktop.ui.focusRing
import moe.boundless.desktop.ui.shell.SidebarItem
import moe.boundless.desktop.ui.shell.SidebarTabs
import moe.boundless.desktop.ui.shell.title
import moe.boundless.ui.app.shell.mintGlyph
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintNavStyle
import moe.boundless.ui.mint.MonoLabel

/** The test tag of the tile for [style]. */
internal fun sidebarStyleTag(style: MintNavStyle): String = "appearance_sidebar_${style.name}"

private val PreviewTabs = listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History)

/**
 * The sidebar looks as tiles side by side, each the real sidebar's tabs with Browse in front, the chosen one ringed in the accent.
 * A click anywhere on a tile picks it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SidebarStylePicker(
    current: MintNavStyle,
    onPick: (MintNavStyle) -> Unit,
) {
    val items = PreviewTabs.map { SidebarItem(it.storedName, it.title(), it.mintGlyph(), if (it == AppTab.Library) 3 else 0) }
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MintNavStyle.entries.forEach { style ->
            Tile(style, style == current, { onPick(style) }) {
                // The tabs are a picture here: clicks go to the tile.
                Box(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                    SidebarTabs(style, items, AppTab.Browse.storedName, labels = 1f, rail = false) { onPick(style) }
                }
            }
        }
    }
}

@Composable
private fun Tile(
    style: MintNavStyle,
    on: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val accent = LocalMintAccent.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val ring by animateColorAsState(
        when {
            on -> accent
            hovered -> MintColors.Body
            else -> MintColors.Line
        },
        tween(MintMotion.PRESS_MS, easing = MintMotion.Ease),
        label = "tileRing",
    )
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .width(TILE_WIDTH)
            .clip(shape)
            .background(MintColors.Page)
            .border(if (on) 1.5.dp else MintMetrics.Hairline, ring, shape)
            .hoverable(source)
            .pointerHoverIcon(PointerIcon.Hand)
            .focusRing(source, shape)
            .semantics(mergeDescendants = true) {
                selected = on
                contentDescription = style.name
            }.clickable(interactionSource = source, indication = null, role = Role.RadioButton, onClick = onClick)
            .testTag(sidebarStyleTag(style))
            .padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(34.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (on) AccentDot(size = 6.dp)
            MonoLabel(style.name, color = if (on) MintColors.Bone else MintColors.Dim)
        }
        content()
    }
}

private val TILE_WIDTH = 176.dp
