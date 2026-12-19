package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.interactive
import moe.boundless.kmp.ui.panel.GlassTile
import moe.boundless.kmp.ui.panel.SettingsRows
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/** The danger red as ink on the current surface, pulled toward the text where the plain red would not read. */
@Composable
internal fun dangerInk(): Color = Color(SettingsRows.dangerInk(MaterialTheme.panel.look.surface))

/**
 * A labelled field for a form: the label above, the text in a glass tile, and the message about it, if any, under it in the danger
 * red. [secret] hides the characters and adds the eye that shows them. [lines] above one makes a text area that grows to that many
 * lines before it scrolls. [onSubmit] runs on Enter of a one line field. Tab moves on to the next field.
 */
@Composable
internal fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    secret: Boolean = false,
    lines: Int = 1,
    imeAction: ImeAction = ImeAction.Next,
    onSubmit: (() -> Unit)? = null,
    focus: FocusRequester? = null,
    tag: String? = null,
) {
    val panel = MaterialTheme.panel
    var revealed by remember { mutableStateOf(false) }
    val hide = secret && !revealed
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = panel.typography.style(TextRole.Meta))
        GlassTile(
            Modifier.fillMaxWidth(),
            radius = PanelRadius.Button,
            padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = lines <= 1,
                    minLines = lines.coerceAtLeast(1),
                    maxLines = if (lines <= 1) 1 else lines + EXTRA_LINES,
                    visualTransformation = if (hide) PasswordVisualTransformation() else VisualTransformation.None,
                    textStyle = panel.typography.style(TextRole.Body).copy(color = if (enabled) panel.text else panel.textMuted),
                    cursorBrush = SolidColor(panel.accent.tint),
                    keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null && lines <= 1) ImeAction.Done else imeAction),
                    keyboardActions = KeyboardActions(onDone = { onSubmit?.invoke() }),
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 24.dp)
                            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                            .semantics { contentDescription = label },
                    decorationBox = { inner -> Box { inner() } },
                )
                if (secret) {
                    Icon(
                        if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        if (revealed) "Hide $label" else "Show $label",
                        Modifier.size(24.dp).interactive({ revealed = !revealed }, CircleShape).padding(2.dp),
                        tint = panel.textMuted,
                    )
                }
            }
        }
        if (error != null) {
            Text(
                error,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = panel.typography.style(TextRole.RowSubtitle).copy(color = dangerInk()),
            )
        }
    }
}

private const val EXTRA_LINES = 4
