package moe.boundless.kmp.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.panel.panelSwitchColors
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

private val MinRowHeight = 48.dp

/**
 * A label and a switch that toggle together, so the whole row is the touch target. [supporting] explains the label. The text is in
 * the row label and subtitle types of the look and the switch takes the accent, for the pages that stack these rows without a
 * settings group.
 */
@Composable
internal fun LibrarySwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val labelStyle = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.text) }
    val supportingStyle = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MinRowHeight)
                .tag(tag)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimens.spaceL),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = labelStyle)
            if (supporting != null) Text(text = supporting, style = supportingStyle)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = panelSwitchColors())
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun LibrarySwitchRowPreview() =
    PreviewLooks {
        Column {
            LibrarySwitchRow(
                label = "Show the All tab",
                checked = true,
                onCheckedChange = {},
                tag = "preview",
                supporting = "Needs a shelf",
            )
            LibrarySwitchRow(label = "Check on charge", checked = false, onCheckedChange = {}, tag = "preview")
        }
    }
