package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.FriendRow
import moe.boundless.core.model.community.NudgesFrom
import moe.boundless.core.model.community.PersonAt
import moe.boundless.core.model.community.SharesFrom
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.friends.FriendNoticeKind
import moe.boundless.feature.social.friends.FriendPrivacyEvent
import moe.boundless.feature.social.friends.FriendPrivacyUiState
import moe.boundless.feature.social.friends.FriendRequestsEvent
import moe.boundless.feature.social.friends.FriendRequestsUiState
import moe.boundless.feature.social.friends.FriendsListEvent
import moe.boundless.feature.social.friends.FriendsListUiState
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cf_accept
import moe.boundless.ui.app.resources.cf_cancel
import moe.boundless.ui.app.resources.cf_decline
import moe.boundless.ui.app.resources.cf_decline_all
import moe.boundless.ui.app.resources.cf_find_reader
import moe.boundless.ui.app.resources.cf_friend_active
import moe.boundless.ui.app.resources.cf_friend_reading
import moe.boundless.ui.app.resources.cf_friend_streak
import moe.boundless.ui.app.resources.cf_friends_count
import moe.boundless.ui.app.resources.cf_friends_empty_body
import moe.boundless.ui.app.resources.cf_friends_empty_title
import moe.boundless.ui.app.resources.cf_friends_reading_now
import moe.boundless.ui.app.resources.cf_notice_blocked
import moe.boundless.ui.app.resources.cf_notice_nudge_sent
import moe.boundless.ui.app.resources.cf_notice_removed
import moe.boundless.ui.app.resources.cf_nudge
import moe.boundless.ui.app.resources.cf_nudged_you
import moe.boundless.ui.app.resources.cf_privacy_blocked
import moe.boundless.ui.app.resources.cf_privacy_last_active
import moe.boundless.ui.app.resources.cf_privacy_nudges
import moe.boundless.ui.app.resources.cf_privacy_nudges_friends
import moe.boundless.ui.app.resources.cf_privacy_nudges_nobody
import moe.boundless.ui.app.resources.cf_privacy_reading
import moe.boundless.ui.app.resources.cf_privacy_requests_default
import moe.boundless.ui.app.resources.cf_privacy_requests_from
import moe.boundless.ui.app.resources.cf_privacy_requests_note
import moe.boundless.ui.app.resources.cf_privacy_share
import moe.boundless.ui.app.resources.cf_privacy_shares
import moe.boundless.ui.app.resources.cf_privacy_shares_friends
import moe.boundless.ui.app.resources.cf_privacy_shares_nobody
import moe.boundless.ui.app.resources.cf_privacy_shares_note
import moe.boundless.ui.app.resources.cf_privacy_streak
import moe.boundless.ui.app.resources.cf_privacy_strip
import moe.boundless.ui.app.resources.cf_privacy_strip_note
import moe.boundless.ui.app.resources.cf_privacy_title
import moe.boundless.ui.app.resources.cf_privacy_title_pages
import moe.boundless.ui.app.resources.cf_requests_count
import moe.boundless.ui.app.resources.cf_requests_empty_body
import moe.boundless.ui.app.resources.cf_requests_empty_title
import moe.boundless.ui.app.resources.cf_requests_incoming
import moe.boundless.ui.app.resources.cf_requests_nudges
import moe.boundless.ui.app.resources.cf_requests_review_all
import moe.boundless.ui.app.resources.cf_requests_sent
import moe.boundless.ui.app.resources.cf_requests_title
import moe.boundless.ui.app.resources.cf_revert
import moe.boundless.ui.app.resources.cf_save
import moe.boundless.ui.app.resources.cf_shares_row
import moe.boundless.ui.app.resources.cf_shares_unopened
import moe.boundless.ui.app.resources.cf_show_more
import moe.boundless.ui.app.resources.cf_unblock
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the friend pages. */
public object FriendsTags {
    public const val LIST: String = "community_friends_list"
    public const val REQUESTS_LIST: String = "community_requests_list"
    public const val PRIVACY_LIST: String = "community_privacy_list"
    public const val REQUESTS_INLINE: String = "community_requests_inline"
    public const val REQUESTS_ALL: String = "community_requests_all"
    public const val REQUEST_ACCEPT: String = "community_request_accept"
    public const val REQUEST_DECLINE: String = "community_request_decline"
    public const val SHARE_ROW: String = "community_shares_row"
    public const val NUDGE: String = "community_nudge"
    public const val SAVE: String = "community_save"
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
}

/** The words of a friends list notice or refusal, or null when there is none. */
@Composable
internal fun friendsNotice(state: FriendsListUiState): String? {
    state.error?.let { return communityErrorText(it) }
    val notice = state.notice ?: return null
    val name =
        state.items
            .firstOrNull { it.person.username == notice.username }
            ?.person
            ?.displayName ?: notice.username
    return when (notice.kind) {
        FriendNoticeKind.NudgeSent -> stringResource(Res.string.cf_notice_nudge_sent, name)
        FriendNoticeKind.Removed -> stringResource(Res.string.cf_notice_removed, name)
        FriendNoticeKind.Blocked -> stringResource(Res.string.cf_notice_blocked, name)
    }
}

/**
 * The friends list inside the home: the requests that wait (at most three, answered in place), a row for unopened shares, who is
 * reading now with a nudge, then everyone else.
 */
@Composable
internal fun FriendsPane(
    state: FriendsListUiState,
    onEvent: (FriendsListEvent) -> Unit,
    requests: FriendRequestsUiState,
    onRequestsEvent: (FriendRequestsEvent) -> Unit,
    unopenedShares: Int,
    actions: CommunityHomeActions,
    options: CommunityOptions,
    onAdd: () -> Unit,
) {
    val signedOut = state.phase == SocialPhase.Failed && state.error is CommunityError.Unauthorized
    val incoming = requests.incoming
    Column(Modifier.fillMaxWidth().testTag(FriendsTags.LIST)) {
        if (!signedOut && incoming.isNotEmpty()) {
            RequestsSection(
                incoming,
                requests.busy,
                reviewAll =
                    requests.outgoing.isNotEmpty() || requests.nudges.isNotEmpty() || incoming.size > CommunityHomeRules.INLINE_REQUESTS,
                actions,
                options,
                onRequestsEvent,
            )
        }
        if (!signedOut && unopenedShares > 0) SharesRow(unopenedShares, actions.openShares)
        when {
            state.phase == SocialPhase.Loading -> {
                Loading()
            }

            state.phase == SocialPhase.Failed -> {
                if (state.error is CommunityError.Unauthorized) {
                    SignedOutNote(state.error)
                } else {
                    CommunityFailure(state.error, { onEvent(FriendsListEvent.Refresh) })
                }
            }

            state.items.isEmpty() -> {
                QuietNote(stringResource(Res.string.cf_friends_empty_title), stringResource(Res.string.cf_friends_empty_body))
                MintTextAction(stringResource(Res.string.cf_find_reader), onAdd, tone = MintTone.Accent)
            }

            else -> {
                val (reading, others) = CommunityHomeRules.split(state.items)
                if (reading.isNotEmpty()) {
                    MintSection(stringResource(Res.string.cf_friends_reading_now))
                    CommunityRows(reading) { _, row -> FriendLine(row, row.person.username in state.busy, actions, options, onEvent) }
                }
                if (others.isNotEmpty()) {
                    MintSection(stringResource(Res.string.cf_friends_count, state.total))
                    CommunityRows(others) { _, row -> FriendLine(row, row.person.username in state.busy, actions, options, onEvent) }
                }
                if (state.more) {
                    MintTextAction(
                        stringResource(Res.string.cf_show_more),
                        { onEvent(FriendsListEvent.LoadMore) },
                        Modifier.padding(top = 8.dp),
                        tone = MintTone.Accent,
                        enabled = !state.loadingMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun FriendLine(
    row: FriendRow,
    busy: Boolean,
    actions: CommunityHomeActions,
    options: CommunityOptions,
    onEvent: (FriendsListEvent) -> Unit,
) {
    val reading = row.readingNow
    val facts = friendFacts(row, options)
    val note =
        when {
            reading == null -> facts
            reading.chapter != null -> stringResource(Res.string.cf_friend_reading, reading.chapter.orEmpty(), reading.title)
            else -> reading.title
        }
    CommunityRow(
        title = row.person.displayName.ifBlank { row.person.username },
        note = note,
        onClick = { actions.openReader(ReaderProfileTarget.of(row.person, friend = true)) },
        leading = {
            Box {
                PersonAvatar(row.person)
                if (reading != null) {
                    Box(
                        Modifier
                            .align(
                                Alignment.BottomEnd,
                            ).size(12.dp)
                            .clip(CircleShape)
                            .background(MintColors.Page)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(CommunityPalette.Ok),
                    )
                }
            }
        },
        trailing =
            if (reading != null) {
                {
                    MintTextAction(
                        stringResource(Res.string.cf_nudge),
                        { onEvent(FriendsListEvent.Nudge(row.person.username)) },
                        Modifier.testTag(FriendsTags.NUDGE),
                        tone = MintTone.Accent,
                        enabled = !busy,
                    )
                }
            } else {
                null
            },
    )
}

@Composable
private fun friendFacts(
    row: FriendRow,
    options: CommunityOptions,
): String? {
    val parts = mutableListOf<String>()
    row.streak?.let { parts += pluralStringResource(Res.plurals.cf_friend_streak, it, it) }
    row.lastActiveMillis?.let { parts += stringResource(Res.string.cf_friend_active, options.ago(it)) }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

/** Shared With You: a compact row that shows only while cards wait, with how many are new. The menu always reaches the inbox. */
@Composable
private fun SharesRow(
    unopened: Int,
    onOpen: () -> Unit,
) {
    val news = pluralStringResource(Res.plurals.cf_shares_unopened, unopened, unopened)
    Column(Modifier.padding(top = 8.dp).testTag(FriendsTags.SHARE_ROW)) {
        Hairline()
        CommunityRow(
            title = stringResource(Res.string.cf_shares_row),
            onClick = onOpen,
            trailing = { TonePill(news, MintColors.Gold, filled = true) },
        )
        Hairline()
    }
}

/** The requests that wait, three at most, each answered in place. Review all opens the page, which also holds sent ones and nudges. */
@Composable
private fun RequestsSection(
    incoming: List<PersonAt>,
    busy: List<String>,
    reviewAll: Boolean,
    actions: CommunityHomeActions,
    options: CommunityOptions,
    onEvent: (FriendRequestsEvent) -> Unit,
) {
    val shown = incoming.take(CommunityHomeRules.INLINE_REQUESTS)
    Column(Modifier.testTag(FriendsTags.REQUESTS_INLINE)) {
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { MintSection(pluralStringResource(Res.plurals.cf_requests_count, incoming.size, incoming.size)) }
            if (reviewAll) {
                MintTextAction(
                    stringResource(Res.string.cf_requests_review_all),
                    actions.openRequests,
                    Modifier.testTag(FriendsTags.REQUESTS_ALL),
                    tone = MintTone.Accent,
                )
            }
        }
        CommunityRows(
            shown,
        ) { _, at -> RequestLine(at, options, actions, answer = { AnswerButtons(at, at.person.username in busy, onEvent) }) }
    }
}

@Composable
private fun AnswerButtons(
    at: PersonAt,
    busy: Boolean,
    onEvent: (FriendRequestsEvent) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        MintTextAction(
            stringResource(Res.string.cf_decline),
            { onEvent(FriendRequestsEvent.Decline(at.person.username)) },
            Modifier.testTag(FriendsTags.REQUEST_DECLINE),
            tone = MintTone.Dim,
            enabled = !busy,
        )
        MintTextAction(
            stringResource(Res.string.cf_accept),
            { onEvent(FriendRequestsEvent.Accept(at.person.username)) },
            Modifier.testTag(FriendsTags.REQUEST_ACCEPT),
            tone = MintTone.Accent,
            enabled = !busy,
        )
    }
}

@Composable
private fun RequestLine(
    at: PersonAt,
    options: CommunityOptions,
    actions: CommunityHomeActions,
    nudge: Boolean = false,
    answer: (@Composable () -> Unit)? = null,
    username: Boolean = false,
) {
    CommunityRow(
        title = at.person.displayName.ifBlank { at.person.username },
        note =
            when {
                nudge -> stringResource(Res.string.cf_nudged_you, options.ago(at.atMillis))
                username -> "@${at.person.username}"
                else -> options.ago(at.atMillis)
            },
        onClick = { actions.openReader(ReaderProfileTarget.of(at.person, friend = nudge)) },
        leading = { PersonAvatar(at.person) },
        trailing = answer?.let { { it() } },
    )
}

/** Friend requests that wait for the reader, the ones they sent, and the nudges they got. */
@Composable
public fun FriendRequestsScreen(
    state: FriendRequestsUiState,
    onEvent: (FriendRequestsEvent) -> Unit,
    onBack: () -> Unit,
    actions: CommunityHomeActions,
    options: CommunityOptions,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val error = state.error?.takeIf { state.phase == SocialPhase.Ready }?.let { communityErrorText(it) }
    CommunityPage(
        stringResource(Res.string.cf_requests_title),
        onBack,
        modifier.testTag(FriendsTags.REQUESTS_LIST),
        contentPadding,
        animate,
        notice = error,
        noticeIsError = true,
        onNoticeShown = { onEvent(FriendRequestsEvent.DismissError) },
    ) {
        when (state.phase) {
            SocialPhase.Loading -> {
                Loading()
            }

            SocialPhase.Failed -> {
                if (state.error is CommunityError.Unauthorized) {
                    SignedOutNote(state.error)
                } else {
                    CommunityFailure(state.error, {
                        onEvent(FriendRequestsEvent.Refresh)
                    })
                }
            }

            SocialPhase.Ready -> {
                if (state.incoming.isEmpty() && state.outgoing.isEmpty() && state.nudges.isEmpty()) {
                    QuietNote(stringResource(Res.string.cf_requests_empty_title), stringResource(Res.string.cf_requests_empty_body))
                }
                if (state.incoming.isNotEmpty()) {
                    MintSection(stringResource(Res.string.cf_requests_incoming))
                    CommunityRows(state.incoming) { _, at ->
                        RequestLine(
                            at,
                            options,
                            actions,
                            username = true,
                            answer = { AnswerButtons(at, at.person.username in state.busy, onEvent) },
                        )
                    }
                    if (state.incoming.size > 1) {
                        MintTextAction(stringResource(Res.string.cf_decline_all), {
                            onEvent(FriendRequestsEvent.DeclineAll)
                        }, Modifier.padding(top = 8.dp), tone = MintTone.Error)
                    }
                }
                if (state.outgoing.isNotEmpty()) {
                    MintSection(stringResource(Res.string.cf_requests_sent))
                    CommunityRows(state.outgoing) { _, at ->
                        RequestLine(at, options, actions, username = true, answer = {
                            MintTextAction(
                                stringResource(Res.string.cf_cancel),
                                { onEvent(FriendRequestsEvent.Cancel(at.person.username)) },
                                tone = MintTone.Dim,
                                enabled = at.person.username !in state.busy,
                            )
                        })
                    }
                }
                if (state.nudges.isNotEmpty()) {
                    MintSection(stringResource(Res.string.cf_requests_nudges))
                    CommunityRows(state.nudges) { _, at -> RequestLine(at, options, actions, nudge = true) }
                }
            }
        }
    }
}

/** What friends can see, who may nudge, the title page strip, and the block list. Changes wait for Save. */
@Composable
public fun FriendPrivacyScreen(
    state: FriendPrivacyUiState,
    onEvent: (FriendPrivacyEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val draft = state.draft
    val error = state.error?.takeIf { state.phase == SocialPhase.Ready }?.let { communityErrorText(it) }
    CommunityPage(
        stringResource(Res.string.cf_privacy_title),
        onBack,
        modifier.testTag(FriendsTags.PRIVACY_LIST),
        contentPadding,
        animate,
        notice = error,
        noticeIsError = true,
        onNoticeShown = { onEvent(FriendPrivacyEvent.DismissError) },
    ) {
        when {
            state.phase == SocialPhase.Loading -> {
                Loading()
            }

            state.phase == SocialPhase.Failed || draft == null -> {
                if (state.error is CommunityError.Unauthorized) {
                    SignedOutNote(state.error)
                } else {
                    CommunityFailure(state.error, {
                        onEvent(FriendPrivacyEvent.Refresh)
                    })
                }
            }

            else -> {
                PrivacyBody(state, draft, onEvent)
            }
        }
    }
}

@Composable
private fun PrivacyBody(
    state: FriendPrivacyUiState,
    draft: moe.boundless.core.model.community.FriendSettings,
    onEvent: (FriendPrivacyEvent) -> Unit,
) {
    MintSection(stringResource(Res.string.cf_privacy_requests_from))
    MintLineRow(
        draft.requestsFrom ?: stringResource(Res.string.cf_privacy_requests_default),
        note = stringResource(Res.string.cf_privacy_requests_note),
    )
    MintSection(stringResource(Res.string.cf_privacy_share))
    MintToggleRow(stringResource(Res.string.cf_privacy_reading), draft.shareReading, { onEvent(FriendPrivacyEvent.SetShareReading(it)) })
    MintToggleRow(stringResource(Res.string.cf_privacy_streak), draft.shareStreak, { onEvent(FriendPrivacyEvent.SetShareStreak(it)) })
    MintToggleRow(stringResource(Res.string.cf_privacy_last_active), draft.shareLastActive, {
        onEvent(FriendPrivacyEvent.SetShareLastActive(it))
    })
    MintSection(stringResource(Res.string.cf_privacy_title_pages))
    MintToggleRow(
        stringResource(Res.string.cf_privacy_strip),
        draft.showInFriendsReading,
        { onEvent(FriendPrivacyEvent.SetShowInFriendsReading(it)) },
        note = stringResource(Res.string.cf_privacy_strip_note),
    )
    MintSection(stringResource(Res.string.cf_privacy_shares))
    val sharesLabels =
        mapOf(
            SharesFrom.Friends to stringResource(Res.string.cf_privacy_shares_friends),
            SharesFrom.Nobody to stringResource(Res.string.cf_privacy_shares_nobody),
        )
    MintChoices(SharesFrom.entries, draft.sharesFrom, { sharesLabels.getValue(it) }, { onEvent(FriendPrivacyEvent.SetSharesFrom(it)) })
    MintBody(stringResource(Res.string.cf_privacy_shares_note), Modifier.padding(top = 8.dp))
    MintSection(stringResource(Res.string.cf_privacy_nudges))
    val nudgeLabels =
        mapOf(
            NudgesFrom.Friends to stringResource(Res.string.cf_privacy_nudges_friends),
            NudgesFrom.Nobody to stringResource(Res.string.cf_privacy_nudges_nobody),
        )
    MintChoices(NudgesFrom.entries, draft.nudgesFrom, { nudgeLabels.getValue(it) }, { onEvent(FriendPrivacyEvent.SetNudgesFrom(it)) })
    if (state.dirty) {
        Row(
            Modifier.fillMaxWidth().padding(top = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MintTextAction(stringResource(Res.string.cf_revert), { onEvent(FriendPrivacyEvent.Revert) }, tone = MintTone.Dim)
            MintButton(
                stringResource(Res.string.cf_save),
                { if (!state.saving) onEvent(FriendPrivacyEvent.Save) },
                Modifier.weight(1f).testTag(FriendsTags.SAVE),
            )
        }
    }
    if (state.blocked.isNotEmpty()) {
        MintSection(stringResource(Res.string.cf_privacy_blocked))
        CommunityRows(state.blocked) { _, person ->
            CommunityRow(
                title = person.displayName.ifBlank { person.username },
                note = "@${person.username}",
                leading = { PersonAvatar(person) },
                trailing = {
                    MintTextAction(
                        stringResource(Res.string.cf_unblock),
                        { onEvent(FriendPrivacyEvent.Unblock(person.username)) },
                        tone = MintTone.Accent,
                        enabled = person.username !in state.busy,
                    )
                },
            )
        }
    }
}
