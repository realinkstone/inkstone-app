package moe.boundless.ui.app.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.RankDraft
import moe.boundless.core.model.community.RankIssue
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.RanksEditorEvent
import moe.boundless.feature.social.guilds.RanksEditorUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_perm_audit
import moe.boundless.ui.app.resources.cg_perm_ban
import moe.boundless.ui.app.resources.cg_perm_goals
import moe.boundless.ui.app.resources.cg_perm_info
import moe.boundless.ui.app.resources.cg_perm_invite
import moe.boundless.ui.app.resources.cg_perm_kick
import moe.boundless.ui.app.resources.cg_perm_ranks
import moe.boundless.ui.app.resources.cg_perm_requests
import moe.boundless.ui.app.resources.cg_perm_shelf
import moe.boundless.ui.app.resources.cg_rank_delete
import moe.boundless.ui.app.resources.cg_rank_delete_body
import moe.boundless.ui.app.resources.cg_rank_delete_title
import moe.boundless.ui.app.resources.cg_rank_down
import moe.boundless.ui.app.resources.cg_rank_issue_colour
import moe.boundless.ui.app.resources.cg_rank_issue_duplicate
import moe.boundless.ui.app.resources.cg_rank_issue_name
import moe.boundless.ui.app.resources.cg_rank_issue_perm
import moe.boundless.ui.app.resources.cg_rank_members
import moe.boundless.ui.app.resources.cg_rank_name
import moe.boundless.ui.app.resources.cg_rank_no_color
import moe.boundless.ui.app.resources.cg_rank_number
import moe.boundless.ui.app.resources.cg_rank_up
import moe.boundless.ui.app.resources.cg_ranks_add
import moe.boundless.ui.app.resources.cg_ranks_title
import moe.boundless.ui.app.resources.cg_revert
import moe.boundless.ui.app.resources.cg_save
import moe.boundless.ui.app.resources.cg_saved
import moe.boundless.ui.app.resources.cg_swatch
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** The ranks of a guild in Mint: rename, order, colour and rights. A rank at or above the reader's own is shown and never changed. */
@Composable
public fun GuildRanksScreen(
    state: RanksEditorUiState,
    onEvent: (RanksEditorEvent) -> Unit,
    nav: GuildNav,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val error = state.error?.let { communityErrorText(it) }
    val notice = error ?: if (state.justSaved) stringResource(Res.string.cg_saved) else null
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(stringResource(Res.string.cg_ranks_title), nav.back, Modifier, contentPadding, animate) {
            when (state.phase) {
                SocialPhase.Loading -> {
                    GuildLoading()
                }

                SocialPhase.Failed -> {
                    CommunityFailure(state.error, { onEvent(RanksEditorEvent.Refresh) })
                }

                SocialPhase.Ready -> {
                    if (state.canEdit) {
                        MintTextAction(stringResource(Res.string.cg_ranks_add), {
                            onEvent(RanksEditorEvent.Add)
                        }, Modifier.padding(top = 4.dp), tone = MintTone.Accent)
                    }
                    state.drafts.forEachIndexed { index, draft ->
                        if (index > 0) Hairline()
                        RankBlock(
                            index,
                            draft,
                            editable = state.editable.getOrNull(index) == true,
                            grantable = state.grantable,
                            issues = if (state.showIssues) state.issues.filter { it.touches(index) } else emptyList(),
                            canMoveUp = state.editable.getOrNull(index - 1) == true,
                            canMoveDown = state.editable.getOrNull(index + 1) == true,
                            members = state.saved.firstOrNull { it.id == draft.id }?.members,
                            animate = animate,
                            onEvent = onEvent,
                        )
                    }
                    if (state.showIssues && state.issues.any { it is RankIssue.DuplicatePosition }) {
                        MintBody(stringResource(Res.string.cg_rank_issue_duplicate), color = MintColors.ErrorInk)
                    }
                    if (state.dirty) {
                        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            MintTextAction(stringResource(Res.string.cg_revert), { onEvent(RanksEditorEvent.Discard) })
                            MintTextAction(
                                stringResource(Res.string.cg_save),
                                { onEvent(RanksEditorEvent.Save) },
                                Modifier.testTag(GuildTags.SAVE),
                                tone = MintTone.Accent,
                                enabled = !state.saving,
                            )
                        }
                    }
                }
            }
        }
        GuildToast(
            notice,
            { onEvent(RanksEditorEvent.DismissError) },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError =
                error != null,
        )
    }
}

private fun RankIssue.touches(index: Int): Boolean =
    when (this) {
        is RankIssue.BlankName -> this.index == index
        is RankIssue.PermNotHeld -> this.index == index
        is RankIssue.BadColour -> this.index == index
        is RankIssue.DuplicatePosition -> false
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RankBlock(
    index: Int,
    draft: RankDraft,
    editable: Boolean,
    grantable: List<Perm>,
    issues: List<RankIssue>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    members: Int?,
    animate: Boolean,
    onEvent: (RanksEditorEvent) -> Unit,
) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    if (deleting) {
        GuildConfirm(
            stringResource(Res.string.cg_rank_delete_title),
            stringResource(Res.string.cg_rank_delete_body),
            stringResource(Res.string.cg_rank_delete),
            danger = true,
            animate = animate,
            onConfirm = { onEvent(RanksEditorEvent.Remove(index)) },
            onDismiss = { deleting = false },
        )
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MonoLabel(stringResource(Res.string.cg_rank_number, index + 1), color = MintColors.Bone)
            if (members != null) MonoLabel(stringResource(Res.string.cg_rank_members, members))
        }
        if (editable) {
            MintTextField(
                draft.name,
                { onEvent(RanksEditorEvent.Rename(index, it)) },
                placeholder = stringResource(Res.string.cg_rank_name),
                isError = issues.any { it is RankIssue.BlankName },
            )
            val colours = GuildRules.RankColours
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                GuildColourDot(MintColors.Line, draft.color == null, stringResource(Res.string.cg_rank_no_color)) {
                    onEvent(RanksEditorEvent.SetColor(index, null))
                }
                colours.forEachIndexed { i, hex ->
                    GuildColourDot(
                        CommunityPalette.hex(hex),
                        draft.color.equals(hex, ignoreCase = true),
                        stringResource(Res.string.cg_swatch, i + 1, colours.size),
                    ) { onEvent(RanksEditorEvent.SetColor(index, hex)) }
                }
            }
        } else {
            BasicText(draft.name, style = MintType.title(LocalMintFonts.current))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Perm.entries.forEach { perm ->
                val held = perm in draft.perms
                if (editable && perm in grantable) {
                    MintTextAction(permLabel(perm), { onEvent(RanksEditorEvent.TogglePerm(index, perm)) }, dot = held)
                } else if (held) {
                    TonePill(permLabel(perm), MintColors.Dim, Modifier.padding(vertical = 10.dp))
                }
            }
        }
        issues.forEach { MintBody(issueText(it), color = MintColors.ErrorInk) }
        if (editable) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                MintTextAction(stringResource(Res.string.cg_rank_up), { onEvent(RanksEditorEvent.Move(index, -1)) }, enabled = canMoveUp)
                MintTextAction(stringResource(Res.string.cg_rank_down), { onEvent(RanksEditorEvent.Move(index, 1)) }, enabled = canMoveDown)
                MintTextAction(
                    stringResource(Res.string.cg_rank_delete),
                    { if (draft.id == null) onEvent(RanksEditorEvent.Remove(index)) else deleting = true },
                    tone = MintTone.Error,
                )
            }
        }
    }
}

@Composable
private fun issueText(issue: RankIssue): String =
    stringResource(
        when (issue) {
            is RankIssue.BlankName -> Res.string.cg_rank_issue_name
            is RankIssue.PermNotHeld -> Res.string.cg_rank_issue_perm
            is RankIssue.BadColour -> Res.string.cg_rank_issue_colour
            is RankIssue.DuplicatePosition -> Res.string.cg_rank_issue_duplicate
        },
    )

@Composable
private fun permLabel(perm: Perm): String =
    stringResource(
        when (perm) {
            Perm.Invite -> Res.string.cg_perm_invite
            Perm.ManageRequests -> Res.string.cg_perm_requests
            Perm.Kick -> Res.string.cg_perm_kick
            Perm.Ban -> Res.string.cg_perm_ban
            Perm.ManageInfo -> Res.string.cg_perm_info
            Perm.ManageRanks -> Res.string.cg_perm_ranks
            Perm.ManageGoals -> Res.string.cg_perm_goals
            Perm.ManageShelf -> Res.string.cg_perm_shelf
            Perm.ViewAudit -> Res.string.cg_perm_audit
        },
    )
