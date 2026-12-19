package moe.boundless.ui.app.share

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.community.ShareSkipReason
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.shares.ShareSendEvent
import moe.boundless.feature.social.shares.ShareSendUiState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.share_counter
import moe.boundless.ui.app.resources.share_done
import moe.boundless.ui.app.resources.share_failed
import moe.boundless.ui.app.resources.share_limit
import moe.boundless.ui.app.resources.share_line_art
import moe.boundless.ui.app.resources.share_line_binge
import moe.boundless.ui.app.resources.share_line_cozy
import moe.boundless.ui.app.resources.share_line_hype
import moe.boundless.ui.app.resources.share_line_must_read
import moe.boundless.ui.app.resources.share_line_ours
import moe.boundless.ui.app.resources.share_line_peak
import moe.boundless.ui.app.resources.share_line_slow_burn
import moe.boundless.ui.app.resources.share_line_tissues
import moe.boundless.ui.app.resources.share_line_twists
import moe.boundless.ui.app.resources.share_loading
import moe.boundless.ui.app.resources.share_no_friends_body
import moe.boundless.ui.app.resources.share_no_friends_title
import moe.boundless.ui.app.resources.share_no_match
import moe.boundless.ui.app.resources.share_pick_friends
import moe.boundless.ui.app.resources.share_pick_line
import moe.boundless.ui.app.resources.share_restricted_body
import moe.boundless.ui.app.resources.share_restricted_title
import moe.boundless.ui.app.resources.share_retry
import moe.boundless.ui.app.resources.share_search_hint
import moe.boundless.ui.app.resources.share_send
import moe.boundless.ui.app.resources.share_sending
import moe.boundless.ui.app.resources.share_sent_many
import moe.boundless.ui.app.resources.share_sent_none
import moe.boundless.ui.app.resources.share_sent_one
import moe.boundless.ui.app.resources.share_show_more
import moe.boundless.ui.app.resources.share_skip_blocked
import moe.boundless.ui.app.resources.share_skip_full
import moe.boundless.ui.app.resources.share_skip_not_accepting
import moe.boundless.ui.app.resources.share_skip_not_friend
import moe.boundless.ui.app.resources.share_skip_other
import moe.boundless.ui.app.resources.share_skipped
import moe.boundless.ui.app.resources.share_title
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val AUTO_CLOSE_MS = 1_800L
private const val DIM = 0.4f

/** Tags a test finds the sheet's parts by. */
public object ShareTags {
    public const val SHEET: String = "share.sheet"
    public const val SEND: String = "share.send"
    public const val RESULT: String = "share.result"
    public const val COUNTER: String = "share.counter"
    public const val SEARCH: String = "share.search"

    public fun line(line: ShareLine): String = "share.line.${line.storedName}"

    public fun friend(username: String): String = "share.friend.$username"
}

/**
 * Share with a friend in Mint: the card the friend gets, its line, up to five friends and Send; after a send, who got it and who did
 * not. A clean send closes itself. Stateless over [state].
 */
@Composable
public fun ShareSendSheet(
    state: ShareSendUiState,
    onEvent: (ShareSendEvent) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean = true,
) {
    val close: () -> Unit = {
        onEvent(ShareSendEvent.DismissResult)
        onDismiss()
    }
    MintSheet(
        onDismiss = { if (!state.sending) close() },
        modifier = Modifier.testTag(ShareTags.SHEET),
        title = stringResource(Res.string.share_title),
        animate = animate,
    ) {
        val result = state.result
        if (result != null) ResultBody(state, result, close, animate) else PickBody(state, onEvent)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickBody(
    state: ShareSendUiState,
    onEvent: (ShareSendEvent) -> Unit,
) {
    val accent = LocalMintAccent.current
    Column(Modifier.fillMaxWidth().padding(MintMetrics.Gutter), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Card(state)
        if (state.restricted) {
            Note(stringResource(Res.string.share_restricted_title), stringResource(Res.string.share_restricted_body))
            return@Column
        }
        MonoLabel(stringResource(Res.string.share_pick_line))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ShareLine.entries.forEach { line ->
                val chosen = line == state.line
                val shape = RoundedCornerShape(50)
                Box(
                    Modifier
                        .clip(shape)
                        .then(if (chosen) Modifier.background(accent) else Modifier.border(MintMetrics.Hairline, MintColors.Line, shape))
                        .clickable { onEvent(ShareSendEvent.SetLine(line)) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(ShareTags.line(line)),
                ) { MonoLabel(stringResource(lineText(line)), color = if (chosen) MintColors.Ink else MintColors.Body) }
            }
        }
        Hairline()
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(stringResource(Res.string.share_pick_friends), Modifier.weight(1f))
            MonoLabel(
                stringResource(Res.string.share_counter, state.selectedCount, state.maxFriends),
                Modifier.testTag(ShareTags.COUNTER),
                color = if (state.selectedCount > 0) accent else MintColors.Dim,
            )
        }
        if (state.limitReached) Line(stringResource(Res.string.share_limit, state.maxFriends), accent)
        Friends(state, onEvent)
        state.error?.takeIf { state.phase != SocialPhase.Failed }?.let { Line(stringResource(Res.string.share_failed), MintColors.Error) }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.alpha(if (state.canSend) 1f else DIM).testTag(ShareTags.SEND)) {
            MintButton(
                text = stringResource(if (state.sending) Res.string.share_sending else Res.string.share_send),
                onClick = { if (state.canSend) onEvent(ShareSendEvent.Send) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The card the friend gets: the cover, the title, the source, and the chosen line as the headline. */
@Composable
private fun Card(state: ShareSendUiState) {
    val draft = state.draft
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        val ref = remember(draft.cover) { draft.cover?.takeIf { it.isNotBlank() }?.let { ImageRef(it) } }
        Box(
            Modifier
                .width(64.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(3.dp))
                .background(MintColors.Raised),
            contentAlignment = Alignment.Center,
        ) {
            if (ref == null) {
                BasicText(draft.title.take(1).uppercase(), style = MintType.title(fonts).copy(color = MintColors.Dim))
            } else {
                cover(ref, false, Modifier.matchParentSize())
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(
                "“" + stringResource(lineText(state.line)) + "”",
                style = MintType.title(fonts).copy(color = LocalMintAccent.current, fontSize = 20.sp),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                draft.title,
                style = MintType.body(fonts).copy(color = MintColors.Bone),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            MonoLabel(draft.sourceName)
        }
    }
}

@Composable
private fun Friends(
    state: ShareSendUiState,
    onEvent: (ShareSendEvent) -> Unit,
) {
    when (state.phase) {
        SocialPhase.Loading -> {
            MonoLabel(stringResource(Res.string.share_loading))
        }

        SocialPhase.Failed -> {
            Line(stringResource(Res.string.share_failed), MintColors.Body)
            MintTextAction(stringResource(Res.string.share_retry), { onEvent(ShareSendEvent.Retry) }, tone = MintTone.Accent)
        }

        SocialPhase.Ready -> {
            if (state.friends.isEmpty() && state.query.isBlank() && !state.more) {
                Note(stringResource(Res.string.share_no_friends_title), stringResource(Res.string.share_no_friends_body))
                return
            }
            MintTextField(
                value = state.query,
                onValueChange = { onEvent(ShareSendEvent.SetQuery(it)) },
                placeholder = stringResource(Res.string.share_search_hint),
                modifier = Modifier.fillMaxWidth().testTag(ShareTags.SEARCH),
            )
            if (state.friends.isEmpty()) {
                Line(stringResource(Res.string.share_no_match), MintColors.Body)
            } else {
                Column {
                    state.friends.forEach { row ->
                        val person = row.person
                        MintCheckRow(
                            text = person.displayName.ifBlank { person.username },
                            checked = row.selected,
                            onChange = { onEvent(ShareSendEvent.Toggle(person.username)) },
                            modifier = Modifier.testTag(ShareTags.friend(person.username)),
                            trailing = "@${person.username}",
                        )
                    }
                }
            }
            if (state.more) {
                MintTextAction(
                    stringResource(Res.string.share_show_more),
                    { if (!state.loadingMore) onEvent(ShareSendEvent.LoadMore) },
                    tone = MintTone.Dim,
                )
            }
        }
    }
}

@Composable
private fun ResultBody(
    state: ShareSendUiState,
    result: ShareSendResult,
    onDone: () -> Unit,
    animate: Boolean,
) {
    val names = remember(state.friends) { state.friends.associate { it.person.username to it.person.displayName } }
    val clean = result.skipped.isEmpty() && result.sent.isNotEmpty()
    LaunchedEffect(clean) {
        if (clean) {
            delay(AUTO_CLOSE_MS)
            onDone()
        }
    }
    Column(
        Modifier.fillMaxWidth().padding(MintMetrics.Gutter).testTag(ShareTags.RESULT),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val headline =
            when (result.sent.size) {
                0 -> stringResource(Res.string.share_sent_none)
                1 -> stringResource(Res.string.share_sent_one)
                else -> stringResource(Res.string.share_sent_many, result.sent.size)
            }
        FittedHeadline(headline, largest = 56.sp, animate = animate)
        if (result.skipped.isNotEmpty()) {
            MonoLabel(stringResource(Res.string.share_skipped))
            result.skipped.forEach { skip ->
                val name = names[skip.username]?.takeIf { it.isNotBlank() } ?: "@${skip.username}"
                Line(stringResource(skipText(skip.reason), name), MintColors.Body)
            }
        }
        MintButton(stringResource(Res.string.share_done), onDone, Modifier.fillMaxWidth())
    }
}

@Composable
private fun Note(
    title: String,
    body: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(title, style = MintType.title(LocalMintFonts.current).copy(color = MintColors.Bone))
        Line(body, MintColors.Body)
    }
}

@Composable
private fun Line(
    text: String,
    color: androidx.compose.ui.graphics.Color,
) {
    BasicText(text, style = MintType.body(LocalMintFonts.current).copy(color = color))
}

internal fun lineText(line: ShareLine): StringResource =
    when (line) {
        ShareLine.MustRead -> Res.string.share_line_must_read
        ShareLine.Binge -> Res.string.share_line_binge
        ShareLine.Peak -> Res.string.share_line_peak
        ShareLine.Tissues -> Res.string.share_line_tissues
        ShareLine.Twists -> Res.string.share_line_twists
        ShareLine.Cozy -> Res.string.share_line_cozy
        ShareLine.Hype -> Res.string.share_line_hype
        ShareLine.SlowBurn -> Res.string.share_line_slow_burn
        ShareLine.Art -> Res.string.share_line_art
        ShareLine.Ours -> Res.string.share_line_ours
    }

internal fun skipText(reason: ShareSkipReason): StringResource =
    when (reason) {
        ShareSkipReason.NotFriend -> Res.string.share_skip_not_friend
        ShareSkipReason.Blocked -> Res.string.share_skip_blocked
        ShareSkipReason.NotAccepting -> Res.string.share_skip_not_accepting
        ShareSkipReason.Full -> Res.string.share_skip_full
        ShareSkipReason.Other -> Res.string.share_skip_other
    }
