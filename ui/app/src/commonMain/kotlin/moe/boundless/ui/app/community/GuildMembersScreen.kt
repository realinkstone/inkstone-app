package moe.boundless.ui.app.community

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import moe.boundless.feature.social.friends.SocialPhase
import moe.boundless.feature.social.guilds.MemberRow
import moe.boundless.feature.social.guilds.MembersEvent
import moe.boundless.feature.social.guilds.MembersUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_ban
import moe.boundless.ui.app.resources.cg_ban_member_body
import moe.boundless.ui.app.resources.cg_ban_title
import moe.boundless.ui.app.resources.cg_member_ban
import moe.boundless.ui.app.resources.cg_member_change_rank
import moe.boundless.ui.app.resources.cg_member_no_ranks
import moe.boundless.ui.app.resources.cg_member_remove
import moe.boundless.ui.app.resources.cg_members_empty_body
import moe.boundless.ui.app.resources.cg_members_empty_title
import moe.boundless.ui.app.resources.cg_members_search
import moe.boundless.ui.app.resources.cg_members_title
import moe.boundless.ui.app.resources.cg_menu
import moe.boundless.ui.app.resources.cg_remove
import moe.boundless.ui.app.resources.cg_remove_member_body
import moe.boundless.ui.app.resources.cg_remove_member_title
import moe.boundless.ui.app.resources.cg_show_more
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource

private sealed interface MemberAsk {
    val username: String

    data class Menu(
        override val username: String,
    ) : MemberAsk

    data class Rank(
        override val username: String,
    ) : MemberAsk

    data class Remove(
        override val username: String,
    ) : MemberAsk

    data class Ban(
        override val username: String,
    ) : MemberAsk
}

/** The members of a guild, with the actions the reader's rank allows on each, only for ranks below their own. */
@Composable
public fun GuildMembersScreen(
    state: MembersUiState,
    onEvent: (MembersEvent) -> Unit,
    nav: GuildNav,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var ask by remember { mutableStateOf<MemberAsk?>(null) }
    var query by rememberSaveable { mutableStateOf(state.query) }
    // A query restored after process death is not yet in the view model.
    LaunchedEffect(Unit) { if (query.isNotEmpty() && state.query != query) onEvent(MembersEvent.SetQuery(query)) }
    val error = state.error?.takeIf { state.phase == SocialPhase.Ready }?.let { communityErrorText(it) }
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(stringResource(Res.string.cg_members_title), nav.back, Modifier, contentPadding, animate) {
            MintTextField(
                query,
                {
                    query = it
                    onEvent(MembersEvent.SetQuery(it))
                },
                Modifier.padding(top = 8.dp),
                placeholder = stringResource(Res.string.cg_members_search),
                fieldModifier = Modifier.testTag(GuildTags.SEARCH),
            )
            when (state.phase) {
                SocialPhase.Loading -> {
                    GuildLoading()
                }

                SocialPhase.Failed -> {
                    CommunityFailure(state.error, { onEvent(MembersEvent.Refresh) })
                }

                SocialPhase.Ready -> {
                    if (state.rows.isEmpty()) {
                        QuietNote(stringResource(Res.string.cg_members_empty_title), stringResource(Res.string.cg_members_empty_body))
                    } else {
                        state.rows.forEachIndexed { index, row ->
                            if (index > 0) Hairline()
                            MemberLine(
                                row,
                                busy = row.member.person.username in state.busy,
                                nav = nav,
                                onMenu = { ask = MemberAsk.Menu(it) },
                            )
                        }
                        if (state.more) {
                            MintTextAction(
                                stringResource(Res.string.cg_show_more),
                                { onEvent(MembersEvent.LoadMore) },
                                Modifier.padding(top = 8.dp),
                                tone = MintTone.Accent,
                                enabled = !state.loadingMore,
                            )
                        }
                    }
                }
            }
        }
        GuildToast(
            error,
            { onEvent(MembersEvent.DismissError) },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = true,
        )
    }
    when (val pending = ask) {
        is MemberAsk.Menu -> {
            val row = state.rows.firstOrNull { it.member.person.username == pending.username }
            MintSheet(
                { ask = null },
                title =
                    row
                        ?.member
                        ?.person
                        ?.displayName
                        ?.ifBlank { pending.username } ?: pending.username,
                animate = animate,
            ) {
                if (row?.canChangeRank == true) {
                    MintActionRow(stringResource(Res.string.cg_member_change_rank), { ask = MemberAsk.Rank(pending.username) })
                }
                if (row?.canRemove ==
                    true
                ) {
                    MintActionRow(stringResource(Res.string.cg_member_remove), { ask = MemberAsk.Remove(pending.username) })
                }
                if (row?.canBan == true) MintActionRow(stringResource(Res.string.cg_member_ban), { ask = MemberAsk.Ban(pending.username) })
            }
        }

        is MemberAsk.Rank -> {
            MintSheet({ ask = null }, title = stringResource(Res.string.cg_member_change_rank), animate = animate) {
                if (state.ranks.isEmpty()) MintBody(stringResource(Res.string.cg_member_no_ranks), color = MintColors.Dim)
                for (rank in state.ranks) {
                    MintActionRow(rank.name, {
                        ask = null
                        onEvent(MembersEvent.ChangeRank(pending.username, rank.id))
                    })
                }
            }
        }

        is MemberAsk.Remove -> {
            GuildConfirm(
                stringResource(Res.string.cg_remove_member_title),
                stringResource(Res.string.cg_remove_member_body),
                stringResource(Res.string.cg_remove),
                danger = true,
                animate = animate,
                onConfirm = { onEvent(MembersEvent.Remove(pending.username)) },
                onDismiss = { ask = null },
            )
        }

        is MemberAsk.Ban -> {
            GuildConfirm(
                stringResource(Res.string.cg_ban_title),
                stringResource(Res.string.cg_ban_member_body),
                stringResource(Res.string.cg_ban),
                danger = true,
                animate = animate,
                onConfirm = { onEvent(MembersEvent.Ban(pending.username)) },
                onDismiss = { ask = null },
            )
        }

        null -> {}
    }
}

@Composable
private fun MemberLine(
    row: MemberRow,
    busy: Boolean,
    nav: GuildNav,
    onMenu: (String) -> Unit,
) {
    val person = row.member.person
    val hasActions = row.canChangeRank || row.canRemove || row.canBan
    GuildListRow(
        AnnotatedString(person.displayName.ifBlank { person.username }),
        listOfNotNull(row.member.rankName, row.member.activeState).joinToString(", "),
        onClick = { nav.openReader(person) },
        leading = { PersonAvatar(person) },
        trailing =
            if (hasActions && !busy) {
                { MintTextAction(stringResource(Res.string.cg_menu), { onMenu(person.username) }) }
            } else {
                null
            },
    )
}
