package moe.boundless.ui.app.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.data.social.RequestStatus
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.RequestsQueueEvent
import moe.boundless.feature.social.guilds.RequestsQueueUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_approve
import moe.boundless.ui.app.resources.cg_ban
import moe.boundless.ui.app.resources.cg_ban_requester_body
import moe.boundless.ui.app.resources.cg_ban_title
import moe.boundless.ui.app.resources.cg_cancel
import moe.boundless.ui.app.resources.cg_decline
import moe.boundless.ui.app.resources.cg_decline_body
import moe.boundless.ui.app.resources.cg_decline_reason
import moe.boundless.ui.app.resources.cg_decline_title
import moe.boundless.ui.app.resources.cg_queue_empty_body
import moe.boundless.ui.app.resources.cg_queue_empty_title
import moe.boundless.ui.app.resources.cg_queue_facts
import moe.boundless.ui.app.resources.cg_queue_history
import moe.boundless.ui.app.resources.cg_queue_pending
import moe.boundless.ui.app.resources.cg_queue_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.stringResource

private sealed interface QueueAsk {
    data class Decline(
        val id: String,
    ) : QueueAsk

    data class Ban(
        val id: String,
    ) : QueueAsk
}

/** The join requests of a guild: pending, with Approve, Decline and Ban, or the history that is kept for a while. */
@Composable
public fun GuildQueueScreen(
    state: RequestsQueueUiState,
    onEvent: (RequestsQueueEvent) -> Unit,
    nav: GuildNav,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var ask by remember { mutableStateOf<QueueAsk?>(null) }
    val error = state.error?.takeIf { state.phase == SocialPhase.Ready }?.let { communityErrorText(it) }
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(stringResource(Res.string.cg_queue_title), nav.back, Modifier, contentPadding, animate) {
            val labels =
                mapOf(
                    RequestStatus.Pending to stringResource(Res.string.cg_queue_pending),
                    RequestStatus.History to stringResource(Res.string.cg_queue_history),
                )
            MonoTabs(
                RequestStatus.entries,
                state.status,
                { labels.getValue(it) },
                { onEvent(RequestsQueueEvent.SetStatus(it)) },
                Modifier.padding(top = 8.dp),
            )
            when (state.phase) {
                SocialPhase.Loading -> {
                    GuildLoading()
                }

                SocialPhase.Failed -> {
                    CommunityFailure(state.error, { onEvent(RequestsQueueEvent.Refresh) })
                }

                SocialPhase.Ready -> {
                    if (state.items.isEmpty()) {
                        QuietNote(stringResource(Res.string.cg_queue_empty_title), stringResource(Res.string.cg_queue_empty_body))
                    }
                    state.items.forEachIndexed { index, request ->
                        if (index > 0) Hairline()
                        RequestBlock(
                            request,
                            busy = request.id in state.busy,
                            actionable = state.status == RequestStatus.Pending,
                            onApprove = { onEvent(RequestsQueueEvent.Approve(request.id)) },
                            onDecline = { ask = QueueAsk.Decline(request.id) },
                            onBan = { ask = QueueAsk.Ban(request.id) },
                        )
                    }
                }
            }
        }
        GuildToast(error, {
            onEvent(RequestsQueueEvent.DismissError)
        }, Modifier.align(Alignment.BottomCenter).padding(contentPadding), isError = true)
    }
    when (val pending = ask) {
        is QueueAsk.Decline -> {
            DeclineDialog(
                animate,
                onDecline = { reason -> onEvent(RequestsQueueEvent.Decline(pending.id, reason.ifBlank { null })) },
                onDismiss = { ask = null },
            )
        }

        is QueueAsk.Ban -> {
            GuildConfirm(
                stringResource(Res.string.cg_ban_title),
                stringResource(Res.string.cg_ban_requester_body),
                stringResource(Res.string.cg_ban),
                danger = true,
                animate = animate,
                onConfirm = { onEvent(RequestsQueueEvent.Ban(pending.id)) },
                onDismiss = { ask = null },
            )
        }

        null -> {}
    }
}

@Composable
private fun RequestBlock(
    request: GuildRequest,
    busy: Boolean,
    actionable: Boolean,
    onApprove: () -> Unit,
    onDecline: () -> Unit,
    onBan: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PersonAvatar(request.person)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(request.person.displayName.ifBlank { request.person.username }, style = MintType.title(LocalMintFonts.current))
                BasicText(
                    stringResource(Res.string.cg_queue_facts, request.level, request.chapters, request.streakDays),
                    style = mintNote(LocalMintFonts.current),
                )
            }
        }
        request.answer?.takeIf { it.isNotBlank() }?.let { MintBody("“$it”") }
        if (actionable) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                MintTextAction(stringResource(Res.string.cg_approve), onApprove, tone = MintTone.Accent, enabled = !busy)
                MintTextAction(stringResource(Res.string.cg_decline), onDecline, enabled = !busy)
                MintTextAction(stringResource(Res.string.cg_ban), onBan, tone = MintTone.Error, enabled = !busy)
            }
        }
    }
}

@Composable
private fun DeclineDialog(
    animate: Boolean,
    onDecline: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var reason by rememberSaveable { mutableStateOf("") }
    MintDialog(
        stringResource(Res.string.cg_decline_title),
        onDismiss,
        message = stringResource(Res.string.cg_decline_body),
        animate = animate,
        content = {
            MintTextField(
                reason,
                { reason = it },
                placeholder = stringResource(Res.string.cg_decline_reason),
                singleLine = false,
            )
        },
    ) {
        MintTextAction(stringResource(Res.string.cg_cancel), onDismiss)
        MintTextAction(
            stringResource(Res.string.cg_decline),
            {
                onDismiss()
                onDecline(reason.trim())
            },
            tone = MintTone.Error,
        )
    }
}
