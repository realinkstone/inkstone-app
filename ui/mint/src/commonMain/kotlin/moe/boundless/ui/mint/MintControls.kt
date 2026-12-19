package moe.boundless.ui.mint

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** The Mint switch: a hairline track with a bone knob, the knob in the accent and moved over when on. */
@Composable
public fun MintSwitch(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = LocalMintAccent.current
    val knob by animateColorAsState(if (checked) accent else MintColors.Dim, tween(300))
    val travel by animateDpAsState(if (checked) 20.dp else 0.dp, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
    Box(
        modifier
            .width(44.dp)
            .height(24.dp)
            .clip(CircleShape)
            .border(MintMetrics.Hairline, if (checked) MintColors.Line else MintColors.Dim.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .padding(start = 3.dp)
                .offset(x = travel)
                .size(18.dp)
                .clip(CircleShape)
                .background(knob),
        )
    }
}

/** A settings row: its title and an optional note on the left, a [MintSwitch] on the right; the whole row toggles. */
@Composable
public fun MintToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
) {
    val fonts = LocalMintFonts.current
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(title, style = MintType.title(fonts))
            if (note !=
                null
            ) {
                BasicText(note, style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = MintType.label(fonts).fontSize))
            }
        }
        MintSwitch(checked)
    }
}
