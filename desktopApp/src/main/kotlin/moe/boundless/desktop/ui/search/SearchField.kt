package moe.boundless.desktop.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.interactive
import moe.boundless.kmp.ui.panel.GlassTile
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/**
 * The search field of the tab. The text is the view's and not the state's, so a state arriving late never costs a character. Every
 * change goes to [onTextChange], which tells the holder; the holder waits for a pause in typing. Enter runs the search at once through
 * [onSubmit]. [focus] puts the cursor here from outside (Ctrl+F, and the tab opening).
 */
@Composable
internal fun SearchField(
    text: String,
    hint: String,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    focus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val panel = MaterialTheme.panel
    GlassTile(
        modifier.fillMaxWidth(),
        radius = PanelRadius.Button,
        padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = panel.textMuted)
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                singleLine = true,
                textStyle = panel.typography.style(TextRole.Body).copy(color = panel.text),
                cursorBrush = SolidColor(panel.accent.tint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit(text) }),
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .testTag(SearchTags.FIELD)
                        .semantics { contentDescription = hint },
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) {
                            Text(
                                hint,
                                style = panel.typography.style(TextRole.Body),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            if (text.isNotEmpty()) {
                Icon(
                    Icons.Outlined.Close,
                    SearchText.FIELD_CLEAR,
                    Modifier.size(22.dp).interactive({ onTextChange("") }, CircleShape).padding(2.dp),
                    tint = panel.textMuted,
                )
            }
        }
    }
}

/** Test tags of the search field. */
internal object SearchTags {
    const val FIELD = "search_field"
}
