package moe.boundless.ui.app.community

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.JoinStatus
import moe.boundless.feature.social.guilds.ApplyPhase
import moe.boundless.feature.social.guilds.ApplySheetEvent
import moe.boundless.feature.social.guilds.ApplySheetUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_apply_answer_missing
import moe.boundless.ui.app.resources.cg_apply_bars
import moe.boundless.ui.app.resources.cg_apply_send
import moe.boundless.ui.app.resources.cg_apply_sending
import moe.boundless.ui.app.resources.cg_apply_sent
import moe.boundless.ui.app.resources.cg_apply_they_ask
import moe.boundless.ui.app.resources.cg_apply_title
import moe.boundless.ui.app.resources.cg_bar_met
import moe.boundless.ui.app.resources.cg_bar_unmet
import moe.boundless.ui.app.resources.cg_done
import moe.boundless.ui.app.resources.cg_door_banned_body
import moe.boundless.ui.app.resources.cg_door_closed_body
import moe.boundless.ui.app.resources.cg_door_cooldown_body
import moe.boundless.ui.app.resources.cg_door_invite_body
import moe.boundless.ui.app.resources.cg_door_pending_body
import moe.boundless.ui.app.resources.cg_door_unavailable_body
import moe.boundless.ui.app.resources.cg_door_waitlist_body
import moe.boundless.ui.app.resources.cx_err_filtered
import moe.boundless.ui.app.resources.cx_retry
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** The apply sheet of one guild over its state: the question and the field, or the reason the door is shut. */
@Composable
public fun GuildApplySheet(
    state: ApplySheetUiState,
    onEvent: (ApplySheetEvent) -> Unit,
    onDismiss: () -> Unit,
    onSent: () -> Unit,
    animate: Boolean = true,
) {
    val done = {
        onSent()
        onDismiss()
    }
    MintSheet(
        onDismiss = {
            if (state.phase == ApplyPhase.Sent) onSent()
            onDismiss()
        },
        title = stringResource(Res.string.cg_apply_title, state.guildName),
        animate = animate,
    ) {
        when (state.phase) {
            ApplyPhase.Loading -> {
                Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            }

            ApplyPhase.Failed -> {
                MintBody(state.error?.let { communityErrorText(it) }.orEmpty(), color = MintColors.ErrorInk)
                MintTextAction(stringResource(Res.string.cx_retry), { onEvent(ApplySheetEvent.Retry) }, tone = MintTone.Accent)
            }

            ApplyPhase.Sent -> {
                MintBody(stringResource(Res.string.cg_apply_sent))
                Spacer(Modifier.height(14.dp))
                moe.boundless.ui.mint
                    .MintButton(stringResource(Res.string.cg_done), done, Modifier.fillMaxWidth())
            }

            ApplyPhase.Editing, ApplyPhase.Sending -> {
                Editing(state, onEvent, done)
            }
        }
    }
}

@Composable
private fun Editing(
    state: ApplySheetUiState,
    onEvent: (ApplySheetEvent) -> Unit,
    onDone: () -> Unit,
) {
    val blocked = state.blocked
    if (blocked != null) {
        BlockedLines(blocked)
    } else {
        state.question?.let { question ->
            MintSection(stringResource(Res.string.cg_apply_they_ask))
            MintBody(question, color = MintColors.Bone)
            Spacer(Modifier.height(8.dp))
            MintTextField(
                state.answer,
                { onEvent(ApplySheetEvent.SetAnswer(it)) },
                singleLine = false,
                isError = state.answerFiltered || state.answerMissing,
            )
            when {
                state.answerFiltered -> MintBody(stringResource(Res.string.cx_err_filtered), color = MintColors.ErrorInk)
                state.answerMissing -> MintBody(stringResource(Res.string.cg_apply_answer_missing), color = MintColors.ErrorInk)
                else -> Unit
            }
        }
        state.error?.takeIf { !state.answerFiltered }?.let { MintBody(communityErrorText(it), color = MintColors.ErrorInk) }
    }
    val canSend = state.canSend && state.phase == ApplyPhase.Editing
    Spacer(Modifier.height(14.dp))
    GuildButton(
        stringResource(if (state.phase == ApplyPhase.Sending) Res.string.cg_apply_sending else Res.string.cg_apply_send),
        { onEvent(ApplySheetEvent.Submit) },
        Modifier.testTag(GuildTags.APPLY_SEND),
        enabled = canSend,
    )
    if (blocked != null) MintTextAction(stringResource(Res.string.cg_done), onDone, tone = MintTone.Dim)
}

// Why the sheet shows no field: the reader cannot send right now, and the words say which door is shut.
@Composable
private fun BlockedLines(status: JoinStatus) {
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    when (status) {
        is JoinStatus.BarsNotMet -> {
            MintSection(stringResource(Res.string.cg_apply_bars))
            for (check in status.checks) {
                MintLineRow(guildBarText(check)) {
                    MonoLabel(
                        stringResource(if (check.met) Res.string.cg_bar_met else Res.string.cg_bar_unmet),
                        color = if (check.met) LocalMintAccent.current else MintColors.ErrorInk,
                    )
                }
            }
        }

        is JoinStatus.Cooldown -> {
            val days = GuildRules.cooldownDays(daysLeft(status.untilMillis, now))
            MintBody(pluralStringResource(Res.plurals.cg_door_cooldown_body, days, days))
        }

        JoinStatus.Banned -> {
            MintBody(stringResource(Res.string.cg_door_banned_body))
        }

        JoinStatus.Pending -> {
            MintBody(stringResource(Res.string.cg_door_pending_body))
        }

        JoinStatus.Waitlisted -> {
            MintBody(stringResource(Res.string.cg_door_waitlist_body))
        }

        JoinStatus.Closed -> {
            MintBody(stringResource(Res.string.cg_door_closed_body))
        }

        JoinStatus.InviteOnly -> {
            MintBody(stringResource(Res.string.cg_door_invite_body))
        }

        else -> {
            MintBody(stringResource(Res.string.cg_door_unavailable_body))
        }
    }
}
