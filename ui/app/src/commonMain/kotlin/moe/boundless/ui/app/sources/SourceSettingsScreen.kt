package moe.boundless.ui.app.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SourceContentRating
import moe.boundless.feature.sources.settings.AccountUi
import moe.boundless.feature.sources.settings.SettingsFieldUi
import moe.boundless.feature.sources.settings.SettingsGroupUi
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceHeaderUi
import moe.boundless.feature.sources.settings.SourceSettingsEvent
import moe.boundless.feature.sources.settings.SourceSettingsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.srcs_allow_all_hosts
import moe.boundless.ui.app.resources.srcs_always_incognito
import moe.boundless.ui.app.resources.srcs_always_incognito_body
import moe.boundless.ui.app.resources.srcs_cancel
import moe.boundless.ui.app.resources.srcs_clear_login
import moe.boundless.ui.app.resources.srcs_clear_login_confirm
import moe.boundless.ui.app.resources.srcs_clear_login_message
import moe.boundless.ui.app.resources.srcs_enabled
import moe.boundless.ui.app.resources.srcs_header_meta
import moe.boundless.ui.app.resources.srcs_hosts_declared
import moe.boundless.ui.app.resources.srcs_hosts_none
import moe.boundless.ui.app.resources.srcs_language_unknown
import moe.boundless.ui.app.resources.srcs_logged_in
import moe.boundless.ui.app.resources.srcs_login
import moe.boundless.ui.app.resources.srcs_login_hint
import moe.boundless.ui.app.resources.srcs_rating_declared
import moe.boundless.ui.app.resources.srcs_rating_explain
import moe.boundless.ui.app.resources.srcs_rating_overridden
import moe.boundless.ui.app.resources.srcs_remove_confirm
import moe.boundless.ui.app.resources.srcs_remove_message
import moe.boundless.ui.app.resources.srcs_remove_saved_value
import moe.boundless.ui.app.resources.srcs_remove_source
import moe.boundless.ui.app.resources.srcs_remove_title
import moe.boundless.ui.app.resources.srcs_removing
import moe.boundless.ui.app.resources.srcs_secret_saved
import moe.boundless.ui.app.resources.srcs_section_account
import moe.boundless.ui.app.resources.srcs_section_behavior
import moe.boundless.ui.app.resources.srcs_section_network
import moe.boundless.ui.app.resources.srcs_section_rating
import moe.boundless.ui.app.resources.srcs_settings_title
import moe.boundless.ui.app.settings.MintPick
import moe.boundless.ui.app.settings.MintPickRow
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** What a text box sends when it commits: the event, and whether the box empties afterwards. */
internal data class TextCommit(
    val event: SourceSettingsEvent.SetText,
    val clearBox: Boolean,
)

/**
 * The event a text field sends for what was typed in its box, or null for nothing. The rule is the shared
 * [SettingsFieldUi.Text.textToCommit]; a secure box empties once it has sent, because the value must not stay on screen.
 */
internal fun SettingsFieldUi.Text.commitOf(typed: String): TextCommit? {
    val text = textToCommit(typed) ?: return null
    return TextCommit(event = SourceSettingsEvent.SetText(key, text), clearBox = secure)
}

/** The Remove saved value action: an empty text for the key, which is how a secret is taken away on purpose. */
internal fun SettingsFieldUi.Text.removeSavedValueEvent(): SourceSettingsEvent.SetText = SourceSettingsEvent.SetText(key, "")

/** The event a tap on the option with [value] sends: pick it in a select, add or remove it in a multi select. */
internal fun SettingsFieldUi.optionEvent(value: String): SourceSettingsEvent? =
    when (this) {
        is SettingsFieldUi.Select -> SourceSettingsEvent.SetSelect(key, value)
        is SettingsFieldUi.MultiSelect -> SourceSettingsEvent.ToggleMulti(key, value)
        else -> null
    }

/** Whether the field offers Remove saved value: a secure field with a value saved. */
internal fun SettingsFieldUi.Text.offersRemoveSaved(): Boolean = secure && isSet

/** Whether the option with [value] is chosen in a select or a multi select. Any other field has no options. */
internal fun SettingsFieldUi.isOptionSelected(value: String): Boolean =
    when (this) {
        is SettingsFieldUi.Select -> selected == value
        is SettingsFieldUi.MultiSelect -> value in selected
        else -> false
    }

/**
 * One source's settings in the Mint look: the source, the fields it declares, the switches every source has, its login, its content
 * rating, its network access and uninstalling. Stateless: it shows [state] and sends [onEvent]. A removed source shows nothing, as
 * the host is already leaving.
 */
@Composable
public fun SourceSettingsScreen(
    state: SourceSettingsUiState,
    onEvent: (SourceSettingsEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val title = state.header?.name ?: stringResource(Res.string.srcs_settings_title)
    Box(modifier.fillMaxSize()) {
        MintSettingsPage(
            title,
            onBack,
            Modifier.testTag(SourcesTags.SETTINGS_PAGE),
            contentPadding,
            animate,
        ) {
            if (state.phase == SettingsPhase.Loading) MintSpinner(Modifier.padding(top = 32.dp), size = 24.dp)
            if (state.phase == SettingsPhase.Ready) Ready(state, onEvent, animate)
        }
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(SourceSettingsEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding()),
            isError = message?.isError == true,
        )
    }
}

@Composable
private fun Ready(
    state: SourceSettingsUiState,
    onEvent: (SourceSettingsEvent) -> Unit,
    animate: Boolean,
) {
    state.header?.let { Header(it) }
    state.groups.forEachIndexed { index, group -> Group(index, group, onEvent) }
    SourcesSection(stringResource(Res.string.srcs_section_behavior)) {
        MintToggleRow(
            stringResource(Res.string.srcs_enabled),
            state.enabled,
            { onEvent(SourceSettingsEvent.SetEnabled(it)) },
        )
        MintToggleRow(
            stringResource(Res.string.srcs_always_incognito),
            state.alwaysIncognito,
            { onEvent(SourceSettingsEvent.SetAlwaysIncognito(it)) },
            note = stringResource(Res.string.srcs_always_incognito_body),
        )
    }
    state.account?.let { Account(it, onEvent, animate) }
    state.header?.let { Rating(it.declaredRating, state.ratingOverride, onEvent) }
    SourcesSection(stringResource(Res.string.srcs_section_network)) {
        val hosts =
            if (state.declaredHosts.isEmpty()) {
                stringResource(Res.string.srcs_hosts_none)
            } else {
                stringResource(Res.string.srcs_hosts_declared, hostsLine(state.declaredHosts))
            }
        MintToggleRow(
            stringResource(Res.string.srcs_allow_all_hosts),
            state.allowAllHosts,
            { onEvent(SourceSettingsEvent.SetAllowAllHosts(it)) },
            note = hosts,
        )
    }
    Remove(state.header?.name.orEmpty(), state.isRemoving, onEvent, animate)
}

@Composable
private fun Header(header: SourceHeaderUi) {
    val unknown = stringResource(Res.string.srcs_language_unknown)
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        SourceIcon(header.icon, 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            MonoLabel(stringResource(Res.string.srcs_header_meta, header.version, header.language ?: unknown))
            RatingTag(header.declaredRating)
        }
    }
    val description = header.description
    if (!description.isNullOrEmpty()) MintBody(description, Modifier.padding(top = 14.dp))
}

/** One run of the source's own fields under its title. A field is keyed by its key, which the holder keeps unique. */
@Composable
private fun Group(
    index: Int,
    group: SettingsGroupUi,
    onEvent: (SourceSettingsEvent) -> Unit,
) {
    val title = group.title
    if (title != null) {
        SourcesSection(title, Modifier.testTag("srcs_group_$index")) {
            group.fields.forEach { field -> FieldView(field, onEvent) }
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(top = 28.dp).testTag("srcs_group_$index")) {
            Hairline()
            group.fields.forEach { field -> FieldView(field, onEvent) }
        }
    }
}

@Composable
private fun FieldView(
    field: SettingsFieldUi,
    onEvent: (SourceSettingsEvent) -> Unit,
) {
    when (field) {
        is SettingsFieldUi.Text -> {
            TextSetting(field, onEvent)
        }

        is SettingsFieldUi.Toggle -> {
            MintToggleRow(field.label, field.checked, { onEvent(SourceSettingsEvent.SetToggle(field.key, it)) })
        }

        is SettingsFieldUi.Select -> {
            MintPickRow(
                field.label,
                field.options.map { MintPick(it.value, it.label) },
                field.selected,
                { onEvent(SourceSettingsEvent.SetSelect(field.key, it)) },
            )
        }

        is SettingsFieldUi.MultiSelect -> {
            Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                BasicText(field.label, style = MintType.title(LocalMintFonts.current))
                field.options.forEach { option ->
                    MintCheckRow(
                        option.label,
                        field.isOptionSelected(option.value),
                        { field.optionEvent(option.value)?.let(onEvent) },
                    )
                }
            }
        }
    }
}

/**
 * A text box that keeps its own text and commits on done or when it loses focus, never per key, because a write reloads the source.
 * A secure box starts empty even with a secret saved; it says so under the box and offers to remove it.
 */
@Composable
private fun TextSetting(
    field: SettingsFieldUi.Text,
    onEvent: (SourceSettingsEvent) -> Unit,
) {
    var typed by remember(field.key, field.value) { mutableStateOf(field.value) }
    val commit = {
        field.commitOf(typed)?.let { commitment ->
            onEvent(commitment.event)
            if (commitment.clearBox) typed = ""
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        MintTextField(
            value = typed,
            onValueChange = { typed = it },
            label = field.label,
            placeholder = field.placeholder.orEmpty(),
            // Losing focus commits. The first callback, before any focus, finds nothing changed and sends nothing.
            fieldModifier =
                Modifier
                    .testTag(SourcesTags.settingsText(field.key))
                    .onFocusChanged { focus -> if (!focus.isFocused) commit() },
            visualTransformation = if (field.secure) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions =
                KeyboardOptions(
                    autoCorrectEnabled = false,
                    keyboardType = if (field.secure) KeyboardType.Password else KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { commit() }),
        )
        if (field.secure && field.isSet) {
            MintBody(stringResource(Res.string.srcs_secret_saved), Modifier.padding(top = 6.dp), color = MintColors.Dim)
        }
        if (field.offersRemoveSaved()) {
            MintTextAction(
                stringResource(Res.string.srcs_remove_saved_value),
                { onEvent(field.removeSavedValueEvent()) },
                tone = MintTone.Dim,
            )
        }
    }
}

/**
 * The login of the source's website. The log in action is there only when the app can open a browser for it, so the row offers
 * nothing that cannot work.
 */
@Composable
private fun Account(
    account: AccountUi,
    onEvent: (SourceSettingsEvent) -> Unit,
    animate: Boolean,
) {
    var confirmClear by remember { mutableStateOf(false) }
    SourcesSection(stringResource(Res.string.srcs_section_account)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(account.website, style = MintType.title(LocalMintFonts.current))
            if (account.loggedIn) {
                MintBody(stringResource(Res.string.srcs_logged_in), color = MintColors.Dim)
            } else if (account.canLogIn) {
                MintBody(stringResource(Res.string.srcs_login_hint), color = MintColors.Dim)
            }
            Row(
                Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (account.canLogIn) {
                    if (account.busy) {
                        MintTextAction(stringResource(Res.string.srcs_login), {}, enabled = false, tone = MintTone.Dim)
                    } else {
                        MintButton(stringResource(Res.string.srcs_login), { onEvent(SourceSettingsEvent.LogIn) })
                    }
                }
                if (account.loggedIn) {
                    MintTextAction(
                        stringResource(Res.string.srcs_clear_login),
                        { confirmClear = true },
                        enabled = !account.busy,
                        tone = MintTone.Dim,
                    )
                }
                if (account.busy) MintSpinner(Modifier.testTag("srcs_login_busy"), size = 18.dp)
            }
        }
    }
    if (confirmClear) {
        MintDialog(
            title = stringResource(Res.string.srcs_clear_login),
            onDismiss = { confirmClear = false },
            message = stringResource(Res.string.srcs_clear_login_message),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.srcs_cancel), { confirmClear = false }, tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.srcs_clear_login_confirm),
                {
                    confirmClear = false
                    onEvent(SourceSettingsEvent.ClearSavedLogin)
                },
                tone = MintTone.Error,
            )
        }
    }
}

/** The declared rating and the choices that raise or relabel it, with one sentence on what a choice does. */
@Composable
private fun Rating(
    declared: SourceContentRating,
    override: SourceContentRating?,
    onEvent: (SourceSettingsEvent) -> Unit,
) {
    val declaredLabel = stringResource(declared.labelRes())
    val summary =
        if (override == null) {
            stringResource(Res.string.srcs_rating_declared, declaredLabel)
        } else {
            stringResource(Res.string.srcs_rating_overridden, declaredLabel, stringResource(override.overrideLabelRes()))
        }
    val labels = RatingChoices.associateWith { stringResource(it.overrideLabelRes()) }
    SourcesSection(stringResource(Res.string.srcs_section_rating)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(summary, style = MintType.title(LocalMintFonts.current))
            MintChoices(
                RatingChoices,
                override,
                { labels[it].orEmpty() },
                { onEvent(SourceSettingsEvent.SetRatingOverride(it)) },
                optionModifier = { Modifier.testTag(SourcesTags.rating(it)) },
            )
            BasicText(stringResource(Res.string.srcs_rating_explain), style = MintType.note(LocalMintFonts.current))
        }
    }
}

/** Uninstalling, as an action in the error colour, behind a question. */
@Composable
private fun Remove(
    sourceName: String,
    removing: Boolean,
    onEvent: (SourceSettingsEvent) -> Unit,
    animate: Boolean,
) {
    var confirm by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(top = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MintTextAction(
            stringResource(if (removing) Res.string.srcs_removing else Res.string.srcs_remove_source),
            { confirm = true },
            Modifier.testTag(SourcesTags.SETTINGS_REMOVE),
            tone = MintTone.Error,
            enabled = !removing,
        )
        if (removing) MintSpinner(size = 18.dp)
    }
    if (confirm) {
        MintDialog(
            title = stringResource(Res.string.srcs_remove_title),
            onDismiss = { confirm = false },
            message = stringResource(Res.string.srcs_remove_message, sourceName),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.srcs_cancel), { confirm = false }, tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.srcs_remove_confirm),
                {
                    confirm = false
                    onEvent(SourceSettingsEvent.Remove)
                },
                tone = MintTone.Error,
            )
        }
    }
}
