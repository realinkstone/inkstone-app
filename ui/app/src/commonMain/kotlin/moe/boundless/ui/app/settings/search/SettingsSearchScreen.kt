package moe.boundless.ui.app.settings.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.search.SearchResultRow
import moe.boundless.feature.settings.search.SettingsSearchEvent
import moe.boundless.feature.settings.search.SettingsSearchUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.settingssearch_clear
import moe.boundless.ui.app.resources.settingssearch_count
import moe.boundless.ui.app.resources.settingssearch_hint
import moe.boundless.ui.app.resources.settingssearch_none_body
import moe.boundless.ui.app.resources.settingssearch_none_title
import moe.boundless.ui.app.resources.settingssearch_prompt_body
import moe.boundless.ui.app.resources.settingssearch_prompt_title
import moe.boundless.ui.app.resources.settingssearch_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Search Settings page. */
public object SettingsSearchTags {
    public const val SCREEN: String = "settingssearch_screen"
    public const val FIELD: String = "settingssearch_field"
    public const val CLEAR: String = "settingssearch_clear"

    public fun result(id: Int): String = "settingssearch_result_$id"
}

/**
 * The Search Settings page in Mint: a field, and every setting that holds all the words typed, each opening the page the setting
 * lives on. [onNavigate] opens that page.
 */
@Composable
public fun SettingsSearchScreen(
    state: SettingsSearchUiState,
    onEvent: (SettingsSearchEvent) -> Unit,
    onBack: (() -> Unit)?,
    onNavigate: (SettingsDestination) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    extra: @Composable ColumnScope.(query: String) -> Unit = {},
) {
    var query by remember { mutableStateOf(state.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val request = state.navRequest
    LaunchedEffect(request?.id) {
        if (request != null) {
            onNavigate(request.destination)
            onEvent(SettingsSearchEvent.NavHandled(request.id))
        }
    }
    MintSettingsPage(
        stringResource(Res.string.settingssearch_title),
        onBack,
        modifier.testTag(SettingsSearchTags.SCREEN),
        contentPadding,
        animate,
    ) {
        MintTextField(
            query,
            {
                query = it
                onEvent(SettingsSearchEvent.SetQuery(it))
            },
            Modifier.padding(top = 8.dp),
            placeholder = stringResource(Res.string.settingssearch_hint),
            fieldModifier = Modifier.focusRequester(focus).testTag(SettingsSearchTags.FIELD),
            trailing = {
                if (query.isNotEmpty()) {
                    MintTextAction(
                        stringResource(Res.string.settingssearch_clear),
                        {
                            query = ""
                            onEvent(SettingsSearchEvent.SetQuery(""))
                        },
                        Modifier.testTag(SettingsSearchTags.CLEAR),
                        tone = MintTone.Dim,
                    )
                }
            },
        )
        if (!state.hasWords) {
            MintSection(stringResource(Res.string.settingssearch_prompt_title))
            MintBody(stringResource(Res.string.settingssearch_prompt_body), color = MintColors.Dim)
        } else if (state.results.isEmpty()) {
            MintSection(stringResource(Res.string.settingssearch_none_title))
            MintBody(stringResource(Res.string.settingssearch_none_body, state.query.trim()), color = MintColors.Dim)
        } else {
            MintSection(stringResource(Res.string.settingssearch_count, state.results.size))
            for (row in state.results) ResultRow(row) { onEvent(SettingsSearchEvent.Open(row.id)) }
        }
        extra(query)
    }
}

@Composable
private fun ResultRow(
    row: SearchResultRow,
    onClick: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val label =
        buildAnnotatedString {
            for (run in row.label.runs) {
                if (run.hit) withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold)) { append(run.text) } else append(run.text)
            }
        }
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp)
            .testTag(SettingsSearchTags.result(row.id)),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        BasicText(label, style = MintType.title(fonts))
        MonoLabel(row.section.mintCaps(), color = MintColors.Body)
        row.subtitle?.let { MintBody(it, color = MintColors.Dim) }
    }
}
