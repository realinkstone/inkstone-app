package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.interactive
import moe.boundless.kmp.ui.panel.GlassFills
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/**
 * A small button for a row of a list: a pill with a word and, when it helps, an icon before it. [selected] fills it with the accent
 * (a reaction the reader added, a filter that is on). [destructive] draws the word in the danger red for an action that removes
 * something. It is a desktop sized control, 28 dp tall, so a comment or a report can carry several without growing.
 */
@Composable
internal fun ChipButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val danger = dangerInk()
    val ink =
        when {
            !enabled -> theme.textMuted
            selected -> Color(GlassFills.ink(theme.look))
            destructive -> danger
            else -> theme.text
        }
    Row(
        modifier
            .glassFill(
                theme,
                PanelRadius.Pill,
                neutral = !selected,
                visibility = if (enabled) 1f else GlassFills.DISABLED_VISIBILITY,
            ).interactive(onClick, theme.shapes.pill, role = Role.Button, enabled = enabled)
            .semantics { this.selected = selected }
            .padding(horizontal = 12.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = ink)
        FitLabel(label, style = theme.typography.style(TextRole.Meta).copy(color = ink, fontWeight = FontWeight.SemiBold))
    }
}
