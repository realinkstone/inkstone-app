package moe.boundless.ui.mint

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * The tab bar looks as tiles, each one the real bar over a strip of page, the chosen one ringed in the accent. [current] null is the
 * platform's own bar, shown as a tile with [platformLabel] and [platformNote]. A tap on any part of a tile picks it.
 */
@Composable
public fun MintNavBarPicker(
    current: MintNavStyle?,
    items: List<MintBarItem>,
    platformLabel: String,
    platformNote: String,
    onPick: (MintNavStyle?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val preview = items.getOrNull(2)?.key ?: items.firstOrNull()?.key.orEmpty()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Tile(platformLabel, current == null, { onPick(null) }) {
            BasicText(platformNote, Modifier.padding(horizontal = 16.dp, vertical = 18.dp), style = MintType.body(LocalMintFonts.current))
        }
        MintNavStyle.entries.forEach { style ->
            Tile(style.name, current == style, { onPick(style) }) {
                // The bar is a picture here: taps go to the tile.
                Box(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                    MintNavBar(style, items, preview, { onPick(style) })
                }
            }
        }
    }
}

@Composable
private fun Tile(
    name: String,
    on: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val accent = LocalMintAccent.current
    val ring by animateColorAsState(if (on) accent else MintColors.Line, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MintColors.Page)
            .border(if (on) 1.5.dp else MintMetrics.Hairline, ring, shape)
            .semantics(mergeDescendants = true) {
                selected = on
                contentDescription = name
            }.clickable(role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (on) AccentDot(size = 6.dp)
            MonoLabel(name, color = if (on) MintColors.Bone else MintColors.Dim)
        }
        content()
    }
}
