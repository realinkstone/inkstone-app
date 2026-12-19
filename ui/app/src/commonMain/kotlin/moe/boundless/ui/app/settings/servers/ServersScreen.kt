package moe.boundless.ui.app.settings.servers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import moe.boundless.feature.settings.servers.ServerForm
import moe.boundless.feature.settings.servers.ServerKindChoice
import moe.boundless.feature.settings.servers.ServerTestOutcome
import moe.boundless.feature.settings.servers.ServersEvent
import moe.boundless.feature.settings.servers.ServersUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.servers_add
import moe.boundless.ui.app.resources.servers_add_summary
import moe.boundless.ui.app.resources.servers_address
import moe.boundless.ui.app.resources.servers_address_hint
import moe.boundless.ui.app.resources.servers_address_hint_kavita
import moe.boundless.ui.app.resources.servers_address_hint_opds
import moe.boundless.ui.app.resources.servers_api_key_choice
import moe.boundless.ui.app.resources.servers_api_key_field
import moe.boundless.ui.app.resources.servers_cancel
import moe.boundless.ui.app.resources.servers_connected
import moe.boundless.ui.app.resources.servers_connected_catalog
import moe.boundless.ui.app.resources.servers_empty
import moe.boundless.ui.app.resources.servers_error_title
import moe.boundless.ui.app.resources.servers_fingerprint
import moe.boundless.ui.app.resources.servers_form_title
import moe.boundless.ui.app.resources.servers_kavita_note
import moe.boundless.ui.app.resources.servers_kind
import moe.boundless.ui.app.resources.servers_list
import moe.boundless.ui.app.resources.servers_login_kind
import moe.boundless.ui.app.resources.servers_name
import moe.boundless.ui.app.resources.servers_name_hint
import moe.boundless.ui.app.resources.servers_note
import moe.boundless.ui.app.resources.servers_ok
import moe.boundless.ui.app.resources.servers_opds_note
import moe.boundless.ui.app.resources.servers_password_choice
import moe.boundless.ui.app.resources.servers_password_field
import moe.boundless.ui.app.resources.servers_password_optional
import moe.boundless.ui.app.resources.servers_plain_warning
import moe.boundless.ui.app.resources.servers_remove
import moe.boundless.ui.app.resources.servers_remove_title
import moe.boundless.ui.app.resources.servers_save
import moe.boundless.ui.app.resources.servers_saving
import moe.boundless.ui.app.resources.servers_subject
import moe.boundless.ui.app.resources.servers_sync
import moe.boundless.ui.app.resources.servers_sync_note
import moe.boundless.ui.app.resources.servers_test
import moe.boundless.ui.app.resources.servers_testing
import moe.boundless.ui.app.resources.servers_title
import moe.boundless.ui.app.resources.servers_trust
import moe.boundless.ui.app.resources.servers_untrusted
import moe.boundless.ui.app.resources.servers_username
import moe.boundless.ui.app.resources.servers_username_optional
import moe.boundless.ui.app.resources.servers_uses_api_key
import moe.boundless.ui.app.resources.servers_uses_no_login
import moe.boundless.ui.app.resources.servers_uses_password
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Servers page. */
public object ServersTags {
    public const val SCREEN: String = "servers_screen"
    public const val ADD: String = "servers_add"
    public const val TEST: String = "servers_test"
    public const val SAVE: String = "servers_save"
    public const val TRUST: String = "servers_trust"

    public fun sync(id: String): String = "servers_sync_$id"

    public fun remove(id: String): String = "servers_remove_$id"
}

/** The Servers page in Mint: the servers the reader added, a switch for each one's reading progress, and the Add Server form. */
@Composable
public fun ServersScreen(
    state: ServersUiState,
    onEvent: (ServersEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    Box(modifier.testTag(ServersTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.servers_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            for (server in state.servers) {
                MintSection(server.label)
                MintLineRow(
                    server.address,
                    note =
                        stringResource(
                            if (server.hasLogin) {
                                if (server.usesApiKey) Res.string.servers_uses_api_key else Res.string.servers_uses_password
                            } else {
                                Res.string.servers_uses_no_login
                            },
                        ),
                )
                if (server.canSync) {
                    MintToggleRow(
                        stringResource(Res.string.servers_sync),
                        server.syncProgress,
                        { onEvent(ServersEvent.SetSyncProgress(server.id, it)) },
                        Modifier.testTag(ServersTags.sync(server.id)),
                        note = stringResource(Res.string.servers_sync_note),
                    )
                }
                MintLineRow(stringResource(Res.string.servers_remove)) {
                    MintTextAction(
                        stringResource(Res.string.servers_remove),
                        { onEvent(ServersEvent.AskRemove(server.id)) },
                        Modifier.testTag(ServersTags.remove(server.id)),
                        tone = MintTone.Error,
                    )
                }
            }
            MintSection(stringResource(if (state.servers.isEmpty()) Res.string.servers_empty else Res.string.servers_list))
            MintActionRow(
                stringResource(Res.string.servers_add),
                { onEvent(ServersEvent.AddServer) },
                Modifier.testTag(ServersTags.ADD),
                trailing = "+",
                note = stringResource(Res.string.servers_add_summary),
            )
            MintBody(stringResource(Res.string.servers_note), Modifier.padding(top = 6.dp), MintColors.Dim)
        }
        state.form?.let { ServerFormSheet(it, onEvent, animate) }
        state.removing?.let { row ->
            MintDialog(
                stringResource(Res.string.servers_remove_title),
                { onEvent(ServersEvent.DismissRemove) },
                message = row.label,
                animate = animate,
            ) {
                MintTextAction(stringResource(Res.string.servers_cancel), { onEvent(ServersEvent.DismissRemove) }, tone = MintTone.Dim)
                MintTextAction(stringResource(Res.string.servers_remove), { onEvent(ServersEvent.ConfirmRemove) }, tone = MintTone.Error)
            }
        }
        state.error?.let { message ->
            MintDialog(
                stringResource(Res.string.servers_error_title),
                { onEvent(ServersEvent.DismissError) },
                message = message,
                animate = animate,
            ) {
                MintTextAction(stringResource(Res.string.servers_ok), { onEvent(ServersEvent.DismissError) }, tone = MintTone.Accent)
            }
        }
    }
}

@Composable
private fun ServerFormSheet(
    form: ServerForm,
    onEvent: (ServersEvent) -> Unit,
    animate: Boolean,
) {
    var address by remember { mutableStateOf(form.address) }
    var label by remember { mutableStateOf(form.label) }
    var username by remember { mutableStateOf(form.username) }
    var secret by remember { mutableStateOf(form.secret) }
    val opds = form.kind == ServerKindChoice.Opds
    MintSheet(
        { onEvent(ServersEvent.CancelForm) },
        title = stringResource(Res.string.servers_form_title),
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.servers_cancel), { onEvent(ServersEvent.CancelForm) }, tone = MintTone.Dim)
            MintTextAction(
                stringResource(if (form.saving) Res.string.servers_saving else Res.string.servers_save),
                { onEvent(ServersEvent.Save) },
                Modifier.testTag(ServersTags.SAVE),
                tone = MintTone.Accent,
                enabled = form.canSave,
            )
        },
    ) {
        MonoLabel(stringResource(Res.string.servers_kind), Modifier.padding(top = 14.dp), MintColors.Body)
        MintChoices(
            ServerKindChoice.entries,
            form.kind,
            {
                when (it) {
                    ServerKindChoice.Komga -> "Komga"
                    ServerKindChoice.Kavita -> "Kavita"
                    ServerKindChoice.Opds -> "OPDS"
                }
            },
            { onEvent(ServersEvent.ChooseKind(it)) },
            Modifier.testTag("servers_type"),
        )
        MintTextField(
            address,
            {
                address = it
                if (it != form.address) onEvent(ServersEvent.EditAddress(it))
            },
            Modifier.padding(top = 8.dp),
            label = stringResource(Res.string.servers_address),
            placeholder =
                stringResource(
                    when (form.kind) {
                        ServerKindChoice.Kavita -> Res.string.servers_address_hint_kavita
                        ServerKindChoice.Opds -> Res.string.servers_address_hint_opds
                        ServerKindChoice.Komga -> Res.string.servers_address_hint
                    },
                ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            fieldModifier = Modifier.testTag("servers_address"),
        )
        MintTextField(
            label,
            {
                label = it
                if (it != form.label) onEvent(ServersEvent.EditLabel(it))
            },
            Modifier.padding(top = 8.dp),
            label = stringResource(Res.string.servers_name),
            placeholder = stringResource(Res.string.servers_name_hint),
            fieldModifier = Modifier.testTag("servers_name"),
        )
        if (opds) {
            MintBody(stringResource(Res.string.servers_opds_note), Modifier.padding(top = 12.dp), MintColors.Dim)
        } else {
            MonoLabel(stringResource(Res.string.servers_login_kind), Modifier.padding(top = 16.dp), MintColors.Body)
            val apiKeyName = stringResource(Res.string.servers_api_key_choice)
            val passwordName = stringResource(Res.string.servers_password_choice)
            MintChoices(
                listOf(true, false),
                form.useApiKey,
                { if (it) apiKeyName else passwordName },
                { onEvent(ServersEvent.ChooseApiKey(it)) },
                Modifier.testTag("servers_kind"),
            )
            if (form.useApiKey && form.kind == ServerKindChoice.Kavita) {
                MintBody(stringResource(Res.string.servers_kavita_note), color = MintColors.Dim)
            }
        }
        if (opds || !form.useApiKey) {
            MintTextField(
                username,
                {
                    username = it
                    if (it != form.username) onEvent(ServersEvent.EditUsername(it))
                },
                Modifier.padding(top = 8.dp),
                label = stringResource(if (opds) Res.string.servers_username_optional else Res.string.servers_username),
                fieldModifier = Modifier.testTag("servers_username"),
            )
        }
        MintTextField(
            secret,
            {
                secret = it
                if (it != form.secret) onEvent(ServersEvent.EditSecret(it))
            },
            Modifier.padding(top = 8.dp),
            label =
                stringResource(
                    if (opds) {
                        Res.string.servers_password_optional
                    } else if (form.useApiKey) {
                        Res.string.servers_api_key_field
                    } else {
                        Res.string.servers_password_field
                    },
                ),
            visualTransformation = PasswordVisualTransformation(),
            fieldModifier = Modifier.testTag("servers_secret"),
        )
        MintTextAction(
            stringResource(if (form.testing) Res.string.servers_testing else Res.string.servers_test),
            { onEvent(ServersEvent.TestConnection) },
            Modifier.padding(top = 12.dp).testTag(ServersTags.TEST),
            enabled = form.canTest,
        )
        when (val outcome = form.outcome) {
            is ServerTestOutcome.Connected -> {
                MintBody(
                    if (outcome.catalogTitle != null) {
                        stringResource(Res.string.servers_connected_catalog, outcome.catalogTitle!!, outcome.libraryCount)
                    } else {
                        stringResource(Res.string.servers_connected, outcome.libraryCount)
                    },
                    color = MintColors.Bone,
                )
                if (outcome.plainRemoteWarning) MintBody(stringResource(Res.string.servers_plain_warning), color = MintColors.Error)
            }

            is ServerTestOutcome.UntrustedCertificate -> {
                MintBody(stringResource(Res.string.servers_untrusted), color = MintColors.Error)
                MintLineRow(stringResource(Res.string.servers_subject)) { MonoLabel(outcome.subject, color = MintColors.Body) }
                MintLineRow(stringResource(Res.string.servers_fingerprint)) { MonoLabel(outcome.fingerprint, color = MintColors.Body) }
                MintTextAction(
                    stringResource(Res.string.servers_trust),
                    { onEvent(ServersEvent.TrustCertificate) },
                    Modifier.testTag(ServersTags.TRUST),
                    tone = MintTone.Accent,
                )
            }

            is ServerTestOutcome.Failed -> {
                MintBody(outcome.message, color = MintColors.Error)
            }

            null -> {}
        }
    }
}
