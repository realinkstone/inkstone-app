package moe.boundless.ui.app.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.GuildSettingsDraft
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.JoinMode
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.GuildSettingsEvent
import moe.boundless.feature.social.guilds.GuildSettingsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_copied
import moe.boundless.ui.app.resources.cg_copy
import moe.boundless.ui.app.resources.cg_expiry_day
import moe.boundless.ui.app.resources.cg_expiry_never
import moe.boundless.ui.app.resources.cg_expiry_week
import moe.boundless.ui.app.resources.cg_invites
import moe.boundless.ui.app.resources.cg_invites_create
import moe.boundless.ui.app.resources.cg_invites_fewer
import moe.boundless.ui.app.resources.cg_invites_more
import moe.boundless.ui.app.resources.cg_invites_note
import moe.boundless.ui.app.resources.cg_invites_revoke
import moe.boundless.ui.app.resources.cg_invites_revoke_body
import moe.boundless.ui.app.resources.cg_invites_revoke_title
import moe.boundless.ui.app.resources.cg_invites_uses
import moe.boundless.ui.app.resources.cg_listed
import moe.boundless.ui.app.resources.cg_listed_note
import moe.boundless.ui.app.resources.cg_listed_private
import moe.boundless.ui.app.resources.cg_mode_closed_note
import moe.boundless.ui.app.resources.cg_mode_invite_note
import moe.boundless.ui.app.resources.cg_mode_open_note
import moe.boundless.ui.app.resources.cg_mode_request_note
import moe.boundless.ui.app.resources.cg_revert
import moe.boundless.ui.app.resources.cg_roleplay_guild
import moe.boundless.ui.app.resources.cg_roleplay_note
import moe.boundless.ui.app.resources.cg_save
import moe.boundless.ui.app.resources.cg_saved
import moe.boundless.ui.app.resources.cg_settings_about
import moe.boundless.ui.app.resources.cg_settings_ask
import moe.boundless.ui.app.resources.cg_settings_ask_note
import moe.boundless.ui.app.resources.cg_settings_bar_chapters
import moe.boundless.ui.app.resources.cg_settings_bar_days
import moe.boundless.ui.app.resources.cg_settings_bar_none
import moe.boundless.ui.app.resources.cg_settings_bar_streak
import moe.boundless.ui.app.resources.cg_settings_bars
import moe.boundless.ui.app.resources.cg_settings_description
import moe.boundless.ui.app.resources.cg_settings_language
import moe.boundless.ui.app.resources.cg_settings_question
import moe.boundless.ui.app.resources.cg_settings_title
import moe.boundless.ui.app.resources.cg_settings_who_can_join
import moe.boundless.ui.app.resources.cg_share
import moe.boundless.ui.app.resources.cg_transfer
import moe.boundless.ui.app.resources.cg_transfer_body
import moe.boundless.ui.app.resources.cg_transfer_button
import moe.boundless.ui.app.resources.cg_transfer_note
import moe.boundless.ui.app.resources.cg_transfer_title
import moe.boundless.ui.app.resources.cg_transfer_username
import moe.boundless.ui.app.resources.cg_transferred
import moe.boundless.ui.app.resources.cx_err_filtered
import moe.boundless.ui.app.resources.cx_mode_closed
import moe.boundless.ui.app.resources.cx_mode_invite
import moe.boundless.ui.app.resources.cx_mode_open
import moe.boundless.ui.app.resources.cx_mode_request
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Join settings of a guild: the mode, the question, the bars, Roleplay and the Discover listing, then invites and the hand over. */
@Composable
public fun GuildSettingsScreen(
    state: GuildSettingsUiState,
    onEvent: (GuildSettingsEvent) -> Unit,
    nav: GuildNav,
    options: CommunityOptions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var copied by remember { mutableStateOf(false) }
    val error = state.error?.let { communityErrorText(it) }
    val notice =
        error
            ?: if (copied) {
                stringResource(Res.string.cg_copied)
            } else if (state.justSaved) {
                stringResource(Res.string.cg_saved)
            } else if (state.transferred) {
                stringResource(Res.string.cg_transferred)
            } else {
                null
            }
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(stringResource(Res.string.cg_settings_title), nav.back, Modifier, contentPadding, animate) {
            val draft = state.draft
            when {
                state.phase == SocialPhase.Loading -> {
                    GuildLoading()
                }

                state.phase == SocialPhase.Failed || draft == null -> {
                    CommunityFailure(state.error, { onEvent(GuildSettingsEvent.Refresh) })
                }

                else -> {
                    ModeSection(draft, state.canEdit, onEvent)
                    TextSection(state, draft, onEvent)
                    BarsSection(draft, state.canEdit, onEvent)
                    FlagsSection(state, draft, onEvent)
                    if (state.canEdit && state.dirty) {
                        Row(
                            Modifier.padding(top = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MintTextAction(stringResource(Res.string.cg_revert), { onEvent(GuildSettingsEvent.Revert) })
                            MintTextAction(
                                stringResource(Res.string.cg_save),
                                { onEvent(GuildSettingsEvent.Save) },
                                Modifier.testTag(GuildTags.SAVE),
                                tone = MintTone.Accent,
                                enabled = !state.saving,
                            )
                        }
                    }
                    if (state.canInvite) {
                        InviteSection(state, onEvent, options, animate, onCopied = { copied = true })
                    }
                    if (state.canTransfer) TransferSection(state.busy, animate, onEvent)
                }
            }
        }
        GuildToast(
            notice,
            {
                copied = false
                onEvent(GuildSettingsEvent.DismissError)
            },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = error != null,
        )
    }
}

@Composable
private fun ModeSection(
    draft: GuildSettingsDraft,
    enabled: Boolean,
    onEvent: (GuildSettingsEvent) -> Unit,
) {
    val labels =
        mapOf(
            JoinMode.Open to stringResource(Res.string.cx_mode_open),
            JoinMode.Request to stringResource(Res.string.cx_mode_request),
            JoinMode.Invite to stringResource(Res.string.cx_mode_invite),
            JoinMode.Closed to stringResource(Res.string.cx_mode_closed),
        )
    MintSection(stringResource(Res.string.cg_settings_who_can_join))
    MintChoices(JoinMode.entries, draft.mode, { labels.getValue(it) }, { if (enabled) onEvent(GuildSettingsEvent.SetMode(it)) })
    MintBody(
        stringResource(
            when (draft.mode) {
                JoinMode.Open -> Res.string.cg_mode_open_note
                JoinMode.Request -> Res.string.cg_mode_request_note
                JoinMode.Invite -> Res.string.cg_mode_invite_note
                JoinMode.Closed -> Res.string.cg_mode_closed_note
            },
        ),
        Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun TextSection(
    state: GuildSettingsUiState,
    draft: GuildSettingsDraft,
    onEvent: (GuildSettingsEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.cg_settings_about))
    MintTextField(
        draft.description,
        { if (state.canEdit) onEvent(GuildSettingsEvent.SetDescription(it)) },
        label = stringResource(Res.string.cg_settings_description),
        singleLine = false,
        isError = state.filteredField == "description",
    )
    if (state.filteredField ==
        "description"
    ) {
        MintBody(stringResource(Res.string.cx_err_filtered), color = moe.boundless.ui.mint.MintColors.ErrorInk)
    }
    // The view model turns a blank question into none, so the toggle and the text are held here.
    var askOn by rememberSaveable { mutableStateOf(draft.question != null) }
    var askText by rememberSaveable { mutableStateOf(draft.question.orEmpty()) }
    LaunchedEffect(draft.question) {
        val saved = draft.question
        if (saved != null) {
            askOn = true
            askText = saved
        } else if (askText.isNotBlank()) {
            askOn = false
            askText = ""
        }
    }
    MintToggleRow(
        stringResource(Res.string.cg_settings_ask),
        askOn,
        { on ->
            if (state.canEdit) {
                askOn = on
                if (!on) {
                    askText = ""
                    onEvent(GuildSettingsEvent.SetQuestion(null))
                }
            }
        },
        note = stringResource(Res.string.cg_settings_ask_note),
    )
    if (askOn) {
        MintTextField(
            askText,
            {
                if (state.canEdit) {
                    askText = it
                    onEvent(GuildSettingsEvent.SetQuestion(it))
                }
            },
            label = stringResource(Res.string.cg_settings_question),
            singleLine = false,
            isError = state.filteredField == "question",
        )
        if (state.filteredField ==
            "question"
        ) {
            MintBody(stringResource(Res.string.cx_err_filtered), color = moe.boundless.ui.mint.MintColors.ErrorInk)
        }
    }
    MintTextField(
        draft.language.orEmpty(),
        { if (state.canEdit) onEvent(GuildSettingsEvent.SetLanguage(it.ifBlank { null })) },
        Modifier.padding(top = 8.dp),
        label = stringResource(Res.string.cg_settings_language),
    )
}

@Composable
private fun BarsSection(
    draft: GuildSettingsDraft,
    enabled: Boolean,
    onEvent: (GuildSettingsEvent) -> Unit,
) {
    val bars = draft.bars
    MintSection(stringResource(Res.string.cg_settings_bars))
    BarField(Res.string.cg_settings_bar_days, bars.accountDays) { if (enabled) onEvent(GuildSettingsEvent.SetBar(BarKind.AccountDays, it)) }
    BarField(Res.string.cg_settings_bar_chapters, bars.chapters) { if (enabled) onEvent(GuildSettingsEvent.SetBar(BarKind.Chapters, it)) }
    BarField(Res.string.cg_settings_bar_streak, bars.streakDays) { if (enabled) onEvent(GuildSettingsEvent.SetBar(BarKind.StreakDays, it)) }
}

@Composable
private fun BarField(
    label: org.jetbrains.compose.resources.StringResource,
    value: Int?,
    onChange: (Int?) -> Unit,
) {
    MintTextField(
        value?.toString().orEmpty(),
        { onChange(GuildRules.barNumber(it)) },
        Modifier.padding(bottom = 6.dp),
        label = stringResource(label),
        placeholder = stringResource(Res.string.cg_settings_bar_none),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun FlagsSection(
    state: GuildSettingsUiState,
    draft: GuildSettingsDraft,
    onEvent: (GuildSettingsEvent) -> Unit,
) {
    Column(Modifier.padding(top = 8.dp)) {
        MintToggleRow(
            stringResource(Res.string.cg_roleplay_guild),
            draft.roleplay,
            { if (state.canEdit) onEvent(GuildSettingsEvent.SetRoleplay(it)) },
            note = stringResource(Res.string.cg_roleplay_note),
        )
        MintToggleRow(
            stringResource(Res.string.cg_listed),
            draft.listed && state.canList,
            { if (state.canEdit && state.canList) onEvent(GuildSettingsEvent.SetListed(it)) },
            note = stringResource(if (state.canList) Res.string.cg_listed_note else Res.string.cg_listed_private),
        )
    }
}

@Composable
private fun InviteSection(
    state: GuildSettingsUiState,
    onEvent: (GuildSettingsEvent) -> Unit,
    options: CommunityOptions,
    animate: Boolean,
    onCopied: () -> Unit,
) {
    var revoking by rememberSaveable { mutableStateOf(false) }
    var expiry by rememberSaveable { mutableStateOf(InviteExpiry.Week.key) }
    var uses by rememberSaveable { mutableIntStateOf(10) }
    val chosen = InviteExpiry.entries.firstOrNull { it.key == expiry } ?: InviteExpiry.Week
    val labels =
        mapOf(
            InviteExpiry.Day to stringResource(Res.string.cg_expiry_day),
            InviteExpiry.Week to stringResource(Res.string.cg_expiry_week),
            InviteExpiry.Never to stringResource(Res.string.cg_expiry_never),
        )
    MintSection(stringResource(Res.string.cg_invites))
    MintBody(stringResource(Res.string.cg_invites_note))
    MintChoices(InviteExpiry.entries, chosen, { labels.getValue(it) }, { expiry = it.key }, Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(Res.string.cg_invites_uses, uses), Modifier.weight(1f), style = MintType.title(LocalMintFonts.current))
        MintTextAction("-", { uses = GuildRules.stepUses(uses, -1) }, description = stringResource(Res.string.cg_invites_fewer))
        MintTextAction("+", { uses = GuildRules.stepUses(uses, 1) }, description = stringResource(Res.string.cg_invites_more))
    }
    GuildButton(
        stringResource(Res.string.cg_invites_create),
        { onEvent(GuildSettingsEvent.CreateInvite(chosen, uses)) },
        Modifier.padding(top = 10.dp),
        enabled = !state.busy,
    )
    state.invite?.let { link ->
        val text = GuildRules.inviteText(link)
        BasicText(text, Modifier.padding(top = 10.dp), style = mintNote(LocalMintFonts.current))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            MintTextAction(
                stringResource(Res.string.cg_copy),
                {
                    options.onCopy(text)
                    onCopied()
                },
            )
            MintTextAction(stringResource(Res.string.cg_share), { options.onShareText(text) })
        }
    }
    MintTextAction(
        stringResource(Res.string.cg_invites_revoke),
        { revoking = true },
        Modifier.padding(top = 4.dp),
        tone = MintTone.Error,
        enabled = !state.busy,
    )
    if (revoking) {
        GuildConfirm(
            stringResource(Res.string.cg_invites_revoke_title),
            stringResource(Res.string.cg_invites_revoke_body),
            stringResource(Res.string.cg_invites_revoke),
            danger = true,
            animate = animate,
            onConfirm = { onEvent(GuildSettingsEvent.RevokeInvites) },
            onDismiss = { revoking = false },
        )
    }
}

@Composable
private fun TransferSection(
    busy: Boolean,
    animate: Boolean,
    onEvent: (GuildSettingsEvent) -> Unit,
) {
    var username by rememberSaveable { mutableStateOf("") }
    var confirming by rememberSaveable { mutableStateOf(false) }
    val target = GuildRules.transferTarget(username)
    MintSection(stringResource(Res.string.cg_transfer))
    MintBody(stringResource(Res.string.cg_transfer_note))
    MintTextField(username, { username = it }, Modifier.padding(top = 8.dp), label = stringResource(Res.string.cg_transfer_username))
    MintTextAction(
        stringResource(Res.string.cg_transfer_button),
        { confirming = true },
        Modifier.padding(top = 4.dp),
        tone = MintTone.Error,
        enabled = target.isNotEmpty() && !busy,
    )
    if (confirming) {
        GuildConfirm(
            stringResource(Res.string.cg_transfer_title, target),
            stringResource(Res.string.cg_transfer_body),
            stringResource(Res.string.cg_transfer_button),
            danger = true,
            animate = animate,
            onConfirm = { onEvent(GuildSettingsEvent.Transfer(target)) },
            onDismiss = { confirming = false },
        )
    }
}
