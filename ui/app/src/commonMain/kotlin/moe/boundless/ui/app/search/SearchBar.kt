package moe.boundless.ui.app.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_field_clear
import moe.boundless.ui.app.resources.search_options
import moe.boundless.ui.app.resources.search_options_active
import moe.boundless.ui.app.resources.search_options_open
import moe.boundless.ui.app.resources.search_refresh
import moe.boundless.ui.app.resources.search_refresh_description
import moe.boundless.ui.app.resources.search_title
import moe.boundless.ui.mint.Cross
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** The padding a [MintTextAction] adds beside its words, so the last one in a bar can be pulled back to the gutter. */
private val ActionInset = 6.dp

/**
 * The bar of the tab: its name with [summary] under it once there are results, then Refresh, which asks every source again and is
 * off while nothing has been searched, and Options, which carries a dot while an option narrows the search.
 */
@Composable
internal fun SearchBar(
    summary: String?,
    searched: Boolean,
    narrows: Boolean,
    onRefresh: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(MintMetrics.BarHeight)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            MonoLabel(stringResource(Res.string.search_title), Modifier.semantics { heading() }, MintColors.Bone)
            if (summary != null) MonoLabel(summary, Modifier.testTag(SearchTags.SUMMARY))
        }
        MintTextAction(
            stringResource(Res.string.search_refresh),
            onRefresh,
            Modifier.testTag(SearchTags.REFRESH),
            enabled = searched,
            description = stringResource(Res.string.search_refresh_description),
        )
        MintTextAction(
            stringResource(Res.string.search_options),
            onOptions,
            Modifier.testTag(SearchTags.OPTIONS),
            dot = narrows,
            description = stringResource(if (narrows) Res.string.search_options_active else Res.string.search_options_open),
        )
    }
}

/**
 * The field under the bar. The text is the view's and not the state's, so a state arriving late never costs a character; the screen
 * tells the holder. The keyboard's search key sends [onSubmit] with the text and puts the keyboard away, and Escape clears the text.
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
    val focusManager = LocalFocusManager.current
    val currentText by rememberUpdatedState(text)
    val currentSubmit by rememberUpdatedState(onSubmit)
    val currentChange by rememberUpdatedState(onTextChange)
    val clear = stringResource(Res.string.search_field_clear)
    MintTextField(
        value = text,
        onValueChange = onTextChange,
        modifier = modifier.padding(horizontal = MintMetrics.Gutter),
        placeholder = hint,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
            KeyboardActions(
                onSearch = {
                    currentSubmit(currentText)
                    focusManager.clearFocus()
                },
            ),
        fieldModifier =
            Modifier
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    val escape = event.type == KeyEventType.KeyDown && event.key == Key.Escape && currentText.isNotEmpty()
                    if (escape) currentChange("")
                    escape
                }.testTag(SearchTags.FIELD),
        trailing =
            if (text.isEmpty()) {
                null
            } else {
                {
                    MintMarkButton(clear, { onTextChange("") }, Modifier.testTag(SearchTags.FIELD_CLEAR)) {
                        Cross(MintColors.Dim, Modifier.size(11.dp))
                    }
                }
            },
    )
}
