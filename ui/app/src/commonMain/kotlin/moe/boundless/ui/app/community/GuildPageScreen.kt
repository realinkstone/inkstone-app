package moe.boundless.ui.app.community

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.community.BarCheck
import moe.boundless.core.model.community.BarKind
import moe.boundless.core.model.community.CommunityRules
import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.JoinStatus
import moe.boundless.core.model.community.Perm
import moe.boundless.feature.social.guilds.GuildNotice
import moe.boundless.feature.social.guilds.GuildPageEvent
import moe.boundless.feature.social.guilds.GuildPageUiState
import moe.boundless.feature.social.guilds.GuildPhase
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_apply
import moe.boundless.ui.app.resources.cg_back_to_discover
import moe.boundless.ui.app.resources.cg_bar_account_days
import moe.boundless.ui.app.resources.cg_bar_chapters
import moe.boundless.ui.app.resources.cg_bar_met
import moe.boundless.ui.app.resources.cg_bar_streak
import moe.boundless.ui.app.resources.cg_bar_unmet
import moe.boundless.ui.app.resources.cg_door_banned_body
import moe.boundless.ui.app.resources.cg_door_banned_title
import moe.boundless.ui.app.resources.cg_door_closed_body
import moe.boundless.ui.app.resources.cg_door_closed_title
import moe.boundless.ui.app.resources.cg_door_cooldown_body
import moe.boundless.ui.app.resources.cg_door_cooldown_title
import moe.boundless.ui.app.resources.cg_door_invite_body
import moe.boundless.ui.app.resources.cg_door_invite_title
import moe.boundless.ui.app.resources.cg_door_pending_body
import moe.boundless.ui.app.resources.cg_door_pending_title
import moe.boundless.ui.app.resources.cg_door_unavailable_body
import moe.boundless.ui.app.resources.cg_door_unavailable_title
import moe.boundless.ui.app.resources.cg_door_waitlist_body
import moe.boundless.ui.app.resources.cg_door_waitlist_title
import moe.boundless.ui.app.resources.cg_goal_progress
import moe.boundless.ui.app.resources.cg_guild_title
import moe.boundless.ui.app.resources.cg_join
import moe.boundless.ui.app.resources.cg_join_waitlist
import moe.boundless.ui.app.resources.cg_leadership
import moe.boundless.ui.app.resources.cg_leave
import moe.boundless.ui.app.resources.cg_leave_body
import moe.boundless.ui.app.resources.cg_leave_title
import moe.boundless.ui.app.resources.cg_manage_look
import moe.boundless.ui.app.resources.cg_manage_look_note
import moe.boundless.ui.app.resources.cg_manage_members
import moe.boundless.ui.app.resources.cg_manage_members_note
import moe.boundless.ui.app.resources.cg_manage_ranks
import moe.boundless.ui.app.resources.cg_manage_ranks_note
import moe.boundless.ui.app.resources.cg_manage_requests
import moe.boundless.ui.app.resources.cg_manage_requests_note
import moe.boundless.ui.app.resources.cg_manage_settings
import moe.boundless.ui.app.resources.cg_manage_settings_note
import moe.boundless.ui.app.resources.cg_menu_discover
import moe.boundless.ui.app.resources.cg_no_guild_body
import moe.boundless.ui.app.resources.cg_no_guild_title
import moe.boundless.ui.app.resources.cg_not_yet
import moe.boundless.ui.app.resources.cg_notice_joined
import moe.boundless.ui.app.resources.cg_notice_left
import moe.boundless.ui.app.resources.cg_notice_waitlisted
import moe.boundless.ui.app.resources.cg_notice_withdrawn
import moe.boundless.ui.app.resources.cg_rank_value
import moe.boundless.ui.app.resources.cg_roleplay
import moe.boundless.ui.app.resources.cg_share_link
import moe.boundless.ui.app.resources.cg_stat_active
import moe.boundless.ui.app.resources.cg_stat_members
import moe.boundless.ui.app.resources.cg_stat_season
import moe.boundless.ui.app.resources.cg_weekly_goal
import moe.boundless.ui.app.resources.cg_withdraw
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/**
 * A guild page in Mint: for a visitor the card, the door and the leaders; for a member the goal and what their rank may manage.
 * [apply] draws the apply sheet of a guild over its own state holder, as the host makes it.
 */
@Composable
public fun GuildPageScreen(
    state: GuildPageUiState,
    onEvent: (GuildPageEvent) -> Unit,
    nav: GuildNav,
    apply: @Composable (slug: String, onDismiss: () -> Unit, onSent: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var applying by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val guild = state.guild
    val noticeText = state.notice?.let { stringResource(noticeRes(it)) }
    val errorText = state.error?.takeIf { state.phase == GuildPhase.Ready }?.let { communityErrorText(it) }
    Box(modifier.fillMaxSize().testTag(GuildTags.LIST)) {
        MintSettingsPage(guild?.card?.name ?: stringResource(Res.string.cg_guild_title), nav.back, Modifier, contentPadding, animate) {
            when (state.phase) {
                GuildPhase.Loading -> {
                    GuildLoading()
                }

                GuildPhase.Failed -> {
                    CommunityFailure(state.error, { onEvent(GuildPageEvent.Refresh) })
                }

                GuildPhase.NoGuild -> {
                    QuietNote(stringResource(Res.string.cg_no_guild_title), stringResource(Res.string.cg_no_guild_body))
                    MintTextAction(stringResource(Res.string.cg_menu_discover), nav.openDiscover, tone = MintTone.Accent)
                }

                GuildPhase.Ready -> {
                    if (guild != null) {
                        GuildBody(
                            guild,
                            state,
                            nav,
                            onJoin = { onEvent(GuildPageEvent.Join) },
                            onApply = { applying = true },
                            onWithdraw = { onEvent(GuildPageEvent.Withdraw) },
                            onLeave = { leaving = true },
                        )
                    }
                }
            }
        }
        GuildToast(
            errorText ?: noticeText,
            {
                onEvent(GuildPageEvent.DismissNotice)
                onEvent(GuildPageEvent.DismissError)
            },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = errorText != null,
        )
    }
    if (applying && guild != null) {
        apply(guild.card.slug, { applying = false }, { onEvent(GuildPageEvent.Refresh) })
    }
    if (leaving && guild != null) {
        GuildConfirm(
            stringResource(Res.string.cg_leave_title, guild.card.name),
            stringResource(Res.string.cg_leave_body),
            stringResource(Res.string.cg_leave),
            danger = true,
            animate = animate,
            onConfirm = { onEvent(GuildPageEvent.Leave) },
            onDismiss = { leaving = false },
        )
    }
}

private fun noticeRes(notice: GuildNotice) =
    when (notice) {
        GuildNotice.Joined -> Res.string.cg_notice_joined
        GuildNotice.Waitlisted -> Res.string.cg_notice_waitlisted
        GuildNotice.Withdrawn -> Res.string.cg_notice_withdrawn
        GuildNotice.Left -> Res.string.cg_notice_left
    }

@Composable
private fun GuildBody(
    guild: Guild,
    state: GuildPageUiState,
    nav: GuildNav,
    onJoin: () -> Unit,
    onApply: () -> Unit,
    onWithdraw: () -> Unit,
    onLeave: () -> Unit,
) {
    Hero(guild)
    val status = state.status
    if (status != null && status != JoinStatus.Member) {
        Door(status, guild.viewer.barChecks, state.busy, onJoin, onApply, onWithdraw, nav.openDiscover)
    }
    if (status == JoinStatus.Member) guild.weeklyGoal?.let { Goal(it.done, it.target) }
    if (guild.leadership.isNotEmpty()) {
        MintSection(stringResource(Res.string.cg_leadership))
        guild.leadership.forEachIndexed { index, leader ->
            if (index > 0) Hairline()
            GuildListRow(
                taggedName(leader.person.displayName.ifBlank { leader.person.username }, ""),
                leader.rankName,
                onClick = { nav.openReader(leader.person) },
                leading = { PersonAvatar(leader.person) },
            )
        }
    }
    nav.shareGuild?.let { share ->
        MintTextAction(stringResource(Res.string.cg_share_link), { share(guild.card.slug) }, Modifier.padding(top = 12.dp))
    }
    if (status == JoinStatus.Member) {
        Manage(guild, nav)
        MintTextAction(
            stringResource(Res.string.cg_leave),
            onLeave,
            Modifier.padding(top = 12.dp),
            tone = MintTone.Error,
            enabled = !state.busy,
        )
    }
}

@Composable
private fun Hero(guild: Guild) {
    val card = guild.card
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(4.dp)
    ProfileCardFrame(card.look, Modifier.fillMaxWidth().padding(top = 8.dp), shape) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MintColors.Surface)
                .border(MintMetrics.Hairline, MintColors.Line, shape),
        ) {
            GuildBanner(card.look, card.tag)
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText(card.name, style = MintType.display(fonts).copy(fontSize = 26.sp, lineHeight = 30.sp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ModePill(card.mode)
                    if (card.roleplay) TonePill(stringResource(Res.string.cg_roleplay), CommunityPalette.Roleplay, filled = true)
                    card.medal?.let { SeasonChip(it, place = card.seasonRank) }
                }
                if (guild.description.isNotBlank()) MintBody(guild.description)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Fact(card.members.toString(), stringResource(Res.string.cg_stat_members))
                    Fact(card.active.toString(), stringResource(Res.string.cg_stat_active))
                    val rank = card.seasonRank
                    if (rank != null && card.medal == null) {
                        Fact(stringResource(Res.string.cg_rank_value, rank), stringResource(Res.string.cg_stat_season))
                    }
                }
            }
        }
    }
}

@Composable
private fun Fact(
    value: String,
    label: String,
) {
    Column {
        BasicText(value, style = MintType.figure(LocalMintFonts.current))
        MonoLabel(label)
    }
}

@Composable
private fun Door(
    status: JoinStatus,
    allChecks: List<BarCheck>,
    busy: Boolean,
    onJoin: () -> Unit,
    onApply: () -> Unit,
    onWithdraw: () -> Unit,
    onDiscover: () -> Unit,
) {
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (status) {
            is JoinStatus.CanJoin -> {
                GuildButton(
                    stringResource(if (status.waitlist) Res.string.cg_join_waitlist else Res.string.cg_join),
                    onJoin,
                    Modifier.testTag(GuildTags.JOIN),
                    enabled = !busy,
                )
            }

            JoinStatus.CanApply -> {
                GuildButton(stringResource(Res.string.cg_apply), onApply, Modifier.testTag(GuildTags.APPLY), enabled = !busy)
            }

            JoinStatus.Pending -> {
                StateCard(
                    stringResource(Res.string.cg_door_pending_title),
                    stringResource(Res.string.cg_door_pending_body),
                    stringResource(Res.string.cg_withdraw),
                    onWithdraw,
                    !busy,
                )
            }

            JoinStatus.Waitlisted -> {
                StateCard(
                    stringResource(Res.string.cg_door_waitlist_title),
                    stringResource(Res.string.cg_door_waitlist_body),
                    stringResource(Res.string.cg_withdraw),
                    onWithdraw,
                    !busy,
                )
            }

            is JoinStatus.Cooldown -> {
                val days = GuildRules.cooldownDays(daysLeft(status.untilMillis, now))
                StateCard(
                    stringResource(Res.string.cg_door_cooldown_title),
                    pluralStringResource(Res.plurals.cg_door_cooldown_body, days, days),
                    stringResource(Res.string.cg_back_to_discover),
                    onDiscover,
                )
            }

            JoinStatus.Banned -> {
                StateCard(stringResource(Res.string.cg_door_banned_title), stringResource(Res.string.cg_door_banned_body))
            }

            JoinStatus.Closed -> {
                StateCard(stringResource(Res.string.cg_door_closed_title), stringResource(Res.string.cg_door_closed_body))
            }

            JoinStatus.InviteOnly -> {
                StateCard(stringResource(Res.string.cg_door_invite_title), stringResource(Res.string.cg_door_invite_body))
            }

            is JoinStatus.BarsNotMet -> {
                GuildBarLines(allChecks.ifEmpty { status.checks })
                MintTextAction(stringResource(Res.string.cg_not_yet), {}, enabled = false)
            }

            JoinStatus.Unavailable -> {
                StateCard(stringResource(Res.string.cg_door_unavailable_title), stringResource(Res.string.cg_door_unavailable_body))
            }

            JoinStatus.Member -> {}
        }
    }
}

/** A door state in one block: what it is, what it means, and at most one way on. */
@Composable
private fun StateCard(
    title: String,
    body: String,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(title, style = MintType.title(LocalMintFonts.current))
        MintBody(body)
        if (action != null && onAction != null) MintTextAction(action, onAction, tone = MintTone.Accent, enabled = enabled)
    }
}

/** The bar lines of a guild: each says met or not, with the reader's own number. Other members' numbers are never here. */
@Composable
internal fun GuildBarLines(checks: List<BarCheck>) {
    Column {
        checks.forEach { check ->
            Row(
                Modifier.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoLabel(
                    stringResource(if (check.met) Res.string.cg_bar_met else Res.string.cg_bar_unmet),
                    color = if (check.met) CommunityPalette.Ok else MintColors.ErrorInk,
                )
                MintBody(guildBarText(check), color = MintColors.Bone)
            }
        }
    }
}

@Composable
internal fun guildBarText(check: BarCheck): String =
    stringResource(
        when (check.kind) {
            BarKind.AccountDays -> Res.string.cg_bar_account_days
            BarKind.Chapters -> Res.string.cg_bar_chapters
            BarKind.StreakDays -> Res.string.cg_bar_streak
        },
        check.need,
        check.have,
    )

@Composable
private fun Goal(
    done: Int,
    target: Int,
) {
    val fraction = if (target <= 0) 0f else (done.toFloat() / target.toFloat()).coerceIn(0f, 1f)
    val fill = remember { Animatable(0f) }
    LaunchedEffect(fraction) { fill.animateTo(fraction, tween(900)) }
    val accent = LocalMintAccent.current
    Row(
        Modifier.padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Canvas(Modifier.size(54.dp)) {
            val width = 5.dp.toPx()
            val inset = width / 2f
            val arc = Size(size.width - width, size.height - width)
            drawArc(MintColors.Line, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(width))
            drawArc(accent, -90f, 360f * fill.value, false, Offset(inset, inset), arc, style = Stroke(width, cap = StrokeCap.Round))
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            MonoLabel(stringResource(Res.string.cg_weekly_goal))
            BasicText(
                stringResource(Res.string.cg_goal_progress, done.toString(), target.toString()),
                style = MintType.title(LocalMintFonts.current),
            )
        }
    }
}

@Composable
private fun Manage(
    guild: Guild,
    nav: GuildNav,
) {
    val viewer = guild.viewer
    val slug = guild.card.slug
    Column(Modifier.padding(top = 14.dp)) {
        ManageRow(stringResource(Res.string.cg_manage_members), stringResource(Res.string.cg_manage_members_note)) { nav.openMembers(slug) }
        if (CommunityRules.can(viewer, Perm.ManageRequests)) {
            Hairline()
            ManageRow(
                stringResource(Res.string.cg_manage_requests),
                stringResource(Res.string.cg_manage_requests_note),
            ) { nav.openRequests(slug) }
        }
        if (CommunityRules.can(viewer, Perm.ManageRanks)) {
            Hairline()
            ManageRow(stringResource(Res.string.cg_manage_ranks), stringResource(Res.string.cg_manage_ranks_note)) { nav.openRanks(slug) }
        }
        if (CommunityRules.can(viewer, Perm.ManageInfo)) {
            Hairline()
            ManageRow(
                stringResource(Res.string.cg_manage_settings),
                stringResource(Res.string.cg_manage_settings_note),
            ) { nav.openSettings(slug) }
            Hairline()
            ManageRow(stringResource(Res.string.cg_manage_look), stringResource(Res.string.cg_manage_look_note)) { nav.openLook(slug) }
        }
    }
}

@Composable
private fun ManageRow(
    title: String,
    note: String,
    onClick: () -> Unit,
) = MintActionRow(title, onClick, note = note)
