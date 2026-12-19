package moe.boundless.ui.app.community

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.navigation.WebPages
import moe.boundless.feature.social.friends.FriendRelation
import moe.boundless.feature.social.friends.ProfileNotice
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.friends.UserProfileActionsEvent
import moe.boundless.feature.social.friends.UserProfileActionsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cf_accept
import moe.boundless.ui.app.resources.cf_block_body
import moe.boundless.ui.app.resources.cf_block_title
import moe.boundless.ui.app.resources.cf_cancel
import moe.boundless.ui.app.resources.cf_decline
import moe.boundless.ui.app.resources.cf_menu
import moe.boundless.ui.app.resources.cf_notice_blocked
import moe.boundless.ui.app.resources.cf_notice_nudge_sent
import moe.boundless.ui.app.resources.cf_notice_removed
import moe.boundless.ui.app.resources.cf_nudge
import moe.boundless.ui.app.resources.cf_pnotice_accepted
import moe.boundless.ui.app.resources.cf_pnotice_declined
import moe.boundless.ui.app.resources.cf_pnotice_reported
import moe.boundless.ui.app.resources.cf_pnotice_request_cancelled
import moe.boundless.ui.app.resources.cf_pnotice_request_sent
import moe.boundless.ui.app.resources.cf_pnotice_unblocked
import moe.boundless.ui.app.resources.cf_profile_add
import moe.boundless.ui.app.resources.cf_profile_block
import moe.boundless.ui.app.resources.cf_profile_blocked_note
import moe.boundless.ui.app.resources.cf_profile_cancel_request
import moe.boundless.ui.app.resources.cf_profile_friends
import moe.boundless.ui.app.resources.cf_profile_remove
import moe.boundless.ui.app.resources.cf_profile_report
import moe.boundless.ui.app.resources.cf_profile_website
import moe.boundless.ui.app.resources.cf_remove_body
import moe.boundless.ui.app.resources.cf_remove_title
import moe.boundless.ui.app.resources.cf_report_body
import moe.boundless.ui.app.resources.cf_report_send
import moe.boundless.ui.app.resources.cf_report_title
import moe.boundless.ui.app.resources.cf_unblock
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.stringResource

/** The reader a profile page opens on: what the card draws before anything is read. */
public data class ReaderProfileTarget(
    val username: String,
    val name: String,
    val portrait: String?,
    val accent: String?,
    val friend: Boolean,
    val look: Look?,
) {
    internal val shownName: String get() = name.ifBlank { username }

    public companion object {
        internal fun of(
            person: Person,
            friend: Boolean,
        ): ReaderProfileTarget =
            ReaderProfileTarget(person.username, person.displayName, person.portrait, person.accent, friend, person.frame)
    }
}

/** Test tags of the reader profile page. */
public object ReaderProfileTags {
    public const val SCREEN: String = "community_profile_list"
    public const val MENU: String = "community_profile_menu"
    public const val ADD: String = "community_profile_add"
    public const val NUDGE: String = "community_profile_nudge"
}

private enum class Confirm { Block, Remove, Report, Menu }

/** Another reader's card, wearing their frame, and the friend buttons that fit how the two of you stand. */
@Composable
public fun ReaderProfileScreen(
    target: ReaderProfileTarget,
    state: UserProfileActionsUiState,
    onEvent: (UserProfileActionsEvent) -> Unit,
    onBack: () -> Unit,
    options: CommunityOptions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var confirm by rememberSaveable { mutableStateOf<Confirm?>(null) }
    val name = target.shownName
    val notice = state.error?.let { communityErrorText(it) } ?: state.notice?.let { noticeText(it, name) }
    CommunityPage(
        title = name,
        onBack = onBack,
        modifier = modifier.testTag(ReaderProfileTags.SCREEN),
        contentPadding = contentPadding,
        animate = animate,
        notice = notice,
        noticeIsError = state.error != null,
        onNoticeShown = {
            onEvent(UserProfileActionsEvent.DismissNotice)
            onEvent(UserProfileActionsEvent.DismissError)
        },
        actions = {
            MintTextAction(
                stringResource(Res.string.cf_menu),
                { confirm = Confirm.Menu },
                Modifier.testTag(ReaderProfileTags.MENU),
            )
        },
    ) {
        ReaderCard(target)
        Column(Modifier.padding(top = 18.dp)) {
            when (state.phase) {
                SocialPhase.Loading -> MintSpinner(Modifier.padding(vertical = 16.dp), size = 24.dp)
                SocialPhase.Failed -> CommunityFailure(state.error, { onEvent(UserProfileActionsEvent.Refresh) })
                SocialPhase.Ready -> RelationButtons(state, onEvent)
            }
        }
    }
    when (confirm) {
        Confirm.Menu -> {
            MintSheet({ confirm = null }, title = stringResource(Res.string.cf_menu), animate = animate) {
                if (state.canReport) MintActionRow(stringResource(Res.string.cf_profile_report), { confirm = Confirm.Report })
                if (state.relation ==
                    FriendRelation.Friend
                ) {
                    MintActionRow(stringResource(Res.string.cf_profile_remove), { confirm = Confirm.Remove })
                }
                if (state.relation != null && state.relation != FriendRelation.Blocked) {
                    MintActionRow(stringResource(Res.string.cf_profile_block), { confirm = Confirm.Block })
                }
                MintActionRow(
                    stringResource(Res.string.cf_profile_website),
                    {
                        confirm = null
                        options.onOpenUrl(WebPages.profile(target.username))
                    },
                )
            }
        }

        Confirm.Block -> {
            ConfirmDialog(
                stringResource(Res.string.cf_block_title, name),
                stringResource(Res.string.cf_block_body),
                stringResource(Res.string.cf_profile_block),
                danger = true,
                animate = animate,
                onConfirm = { onEvent(UserProfileActionsEvent.Block) },
                onDismiss = { confirm = null },
            )
        }

        Confirm.Remove -> {
            ConfirmDialog(
                stringResource(Res.string.cf_remove_title, name),
                stringResource(Res.string.cf_remove_body),
                stringResource(Res.string.cf_profile_remove),
                danger = true,
                animate = animate,
                onConfirm = { onEvent(UserProfileActionsEvent.Remove) },
                onDismiss = { confirm = null },
            )
        }

        Confirm.Report -> {
            ReportDialog(animate, onSend = { onEvent(UserProfileActionsEvent.Report(it)) }, onDismiss = { confirm = null })
        }

        null -> {}
    }
}

@Composable
private fun noticeText(
    notice: ProfileNotice,
    name: String,
): String =
    when (notice) {
        ProfileNotice.RequestSent -> stringResource(Res.string.cf_pnotice_request_sent, name)
        ProfileNotice.RequestCancelled -> stringResource(Res.string.cf_pnotice_request_cancelled)
        ProfileNotice.Accepted -> stringResource(Res.string.cf_pnotice_accepted, name)
        ProfileNotice.Declined -> stringResource(Res.string.cf_pnotice_declined)
        ProfileNotice.Removed -> stringResource(Res.string.cf_notice_removed, name)
        ProfileNotice.Blocked -> stringResource(Res.string.cf_notice_blocked, name)
        ProfileNotice.Unblocked -> stringResource(Res.string.cf_pnotice_unblocked, name)
        ProfileNotice.NudgeSent -> stringResource(Res.string.cf_notice_nudge_sent, name)
        ProfileNotice.Reported -> stringResource(Res.string.cf_pnotice_reported)
    }

@Composable
private fun ReaderCard(target: ReaderProfileTarget) {
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(4.dp)
    ProfileCardFrame(target.look, Modifier.fillMaxWidth().padding(top = 8.dp), shape) {
        Row(
            Modifier.fillMaxWidth().border(1.dp, MintColors.Line, shape).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            AvatarMark(target.shownName, target.portrait, target.accent, size = 64.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(target.shownName, style = MintType.title(fonts).copy(color = MintColors.Bone))
                BasicText("@${target.username}", style = mintNote(fonts))
            }
        }
    }
}

@Composable
private fun RelationButtons(
    state: UserProfileActionsUiState,
    onEvent: (UserProfileActionsEvent) -> Unit,
) {
    val busy = state.busy
    val fonts = LocalMintFonts.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when (state.relation) {
            FriendRelation.Stranger, null -> {
                MintButton(stringResource(Res.string.cf_profile_add), {
                    if (!busy) onEvent(UserProfileActionsEvent.SendRequest)
                }, Modifier.fillMaxWidth().testTag(ReaderProfileTags.ADD))
            }

            FriendRelation.RequestSent -> {
                MintTextAction(
                    stringResource(Res.string.cf_profile_cancel_request),
                    { onEvent(UserProfileActionsEvent.CancelRequest) },
                    enabled = !busy,
                )
            }

            FriendRelation.RequestReceived -> {
                MintButton(
                    stringResource(Res.string.cf_accept),
                    { if (!busy) onEvent(UserProfileActionsEvent.Accept) },
                    Modifier.fillMaxWidth(),
                )
                MintTextAction(
                    stringResource(Res.string.cf_decline),
                    { onEvent(UserProfileActionsEvent.Decline) },
                    tone = MintTone.Dim,
                    enabled = !busy,
                )
            }

            FriendRelation.Friend -> {
                BasicText(
                    stringResource(Res.string.cf_profile_friends),
                    style = MintType.title(fonts).copy(color = MintColors.Bone, fontWeight = FontWeight.SemiBold),
                )
                if (state.canNudge) {
                    MintTextAction(stringResource(Res.string.cf_nudge), {
                        onEvent(UserProfileActionsEvent.Nudge)
                    }, Modifier.testTag(ReaderProfileTags.NUDGE), tone = MintTone.Accent, enabled = !busy)
                }
            }

            FriendRelation.Blocked -> {
                MintBody(stringResource(Res.string.cf_profile_blocked_note))
                MintTextAction(
                    stringResource(Res.string.cf_unblock),
                    { onEvent(UserProfileActionsEvent.Unblock) },
                    tone = MintTone.Accent,
                    enabled = !busy,
                )
            }
        }
    }
}

/** A question with two answers, in the Mint dialog. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = false,
    animate: Boolean = true,
) {
    MintDialog(title, onDismiss, message = body, animate = animate) {
        MintTextAction(stringResource(Res.string.cf_cancel), onDismiss, tone = MintTone.Dim)
        MintTextAction(
            confirm,
            {
                onDismiss()
                onConfirm()
            },
            tone = if (danger) MintTone.Error else MintTone.Accent,
        )
    }
}

@Composable
private fun ReportDialog(
    animate: Boolean,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by rememberSaveable { mutableStateOf("") }
    MintDialog(
        stringResource(Res.string.cf_report_title),
        onDismiss,
        message = stringResource(Res.string.cf_report_body),
        animate = animate,
        content = { MintTextField(reason, { reason = it }, Modifier.height(96.dp), singleLine = false) },
    ) {
        MintTextAction(stringResource(Res.string.cf_cancel), onDismiss, tone = MintTone.Dim)
        MintTextAction(
            stringResource(Res.string.cf_report_send),
            {
                onDismiss()
                onSend(reason)
            },
            tone = MintTone.Accent,
            enabled = reason.isNotBlank(),
        )
    }
}
