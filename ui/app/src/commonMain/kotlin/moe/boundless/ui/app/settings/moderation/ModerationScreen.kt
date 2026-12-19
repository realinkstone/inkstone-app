@file:OptIn(ExperimentalLayoutApi::class)

package moe.boundless.ui.app.settings.moderation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import moe.boundless.data.moderation.AccountDetail
import moe.boundless.data.moderation.AccountFilter
import moe.boundless.data.moderation.AccountRow
import moe.boundless.data.moderation.AccountSort
import moe.boundless.data.moderation.CommentStanding
import moe.boundless.data.moderation.CommentStatus
import moe.boundless.data.moderation.HeldComment
import moe.boundless.data.moderation.HeldSort
import moe.boundless.data.moderation.LogAction
import moe.boundless.data.moderation.LogEntry
import moe.boundless.data.moderation.ModeratedComment
import moe.boundless.data.moderation.ModerationPerson
import moe.boundless.data.moderation.MuteLength
import moe.boundless.data.moderation.PanelOverview
import moe.boundless.data.moderation.ReportEntry
import moe.boundless.data.moderation.ReportGroup
import moe.boundless.data.moderation.ReportSort
import moe.boundless.data.moderation.ReportStatus
import moe.boundless.data.moderation.ReportSummary
import moe.boundless.data.moderation.StandingEntry
import moe.boundless.feature.settings.moderation.AccountPanelState
import moe.boundless.feature.settings.moderation.AccountsState
import moe.boundless.feature.settings.moderation.CommentsState
import moe.boundless.feature.settings.moderation.HeldState
import moe.boundless.feature.settings.moderation.LogState
import moe.boundless.feature.settings.moderation.ModerationAccess
import moe.boundless.feature.settings.moderation.ModerationEvent
import moe.boundless.feature.settings.moderation.ModerationSection
import moe.boundless.feature.settings.moderation.ModerationUiState
import moe.boundless.feature.settings.moderation.OverviewState
import moe.boundless.feature.settings.moderation.ReportsState
import moe.boundless.feature.settings.moderation.SectionPhase
import moe.boundless.feature.settings.moderation.StandingState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.moderation_a_to_z
import moe.boundless.ui.app.resources.moderation_accounts_count
import moe.boundless.ui.app.resources.moderation_accounts_empty
import moe.boundless.ui.app.resources.moderation_action_banned
import moe.boundless.ui.app.resources.moderation_action_muted
import moe.boundless.ui.app.resources.moderation_action_released
import moe.boundless.ui.app.resources.moderation_action_unbanned
import moe.boundless.ui.app.resources.moderation_action_unmuted
import moe.boundless.ui.app.resources.moderation_all
import moe.boundless.ui.app.resources.moderation_apply_note
import moe.boundless.ui.app.resources.moderation_apply_title
import moe.boundless.ui.app.resources.moderation_apply_username
import moe.boundless.ui.app.resources.moderation_ban
import moe.boundless.ui.app.resources.moderation_ban_message
import moe.boundless.ui.app.resources.moderation_ban_title
import moe.boundless.ui.app.resources.moderation_banned_since
import moe.boundless.ui.app.resources.moderation_bio_clear
import moe.boundless.ui.app.resources.moderation_bio_message
import moe.boundless.ui.app.resources.moderation_bio_save
import moe.boundless.ui.app.resources.moderation_bio_title
import moe.boundless.ui.app.resources.moderation_by
import moe.boundless.ui.app.resources.moderation_cancel
import moe.boundless.ui.app.resources.moderation_chip_banned
import moe.boundless.ui.app.resources.moderation_chip_muted
import moe.boundless.ui.app.resources.moderation_chip_private
import moe.boundless.ui.app.resources.moderation_chip_spoiler
import moe.boundless.ui.app.resources.moderation_chip_verified
import moe.boundless.ui.app.resources.moderation_chip_you
import moe.boundless.ui.app.resources.moderation_clear
import moe.boundless.ui.app.resources.moderation_clear_message
import moe.boundless.ui.app.resources.moderation_clear_reports
import moe.boundless.ui.app.resources.moderation_clear_title
import moe.boundless.ui.app.resources.moderation_cleared
import moe.boundless.ui.app.resources.moderation_close
import moe.boundless.ui.app.resources.moderation_comment_counts
import moe.boundless.ui.app.resources.moderation_comment_gone
import moe.boundless.ui.app.resources.moderation_comments_empty
import moe.boundless.ui.app.resources.moderation_comments_empty_note
import moe.boundless.ui.app.resources.moderation_deleted
import moe.boundless.ui.app.resources.moderation_dismiss
import moe.boundless.ui.app.resources.moderation_edit_bio
import moe.boundless.ui.app.resources.moderation_fact_comments
import moe.boundless.ui.app.resources.moderation_fact_email
import moe.boundless.ui.app.resources.moderation_fact_joined
import moe.boundless.ui.app.resources.moderation_fact_last_sign_in
import moe.boundless.ui.app.resources.moderation_failed
import moe.boundless.ui.app.resources.moderation_filter_banned
import moe.boundless.ui.app.resources.moderation_filter_muted
import moe.boundless.ui.app.resources.moderation_filter_patreon
import moe.boundless.ui.app.resources.moderation_filter_private
import moe.boundless.ui.app.resources.moderation_filter_role
import moe.boundless.ui.app.resources.moderation_filter_verified
import moe.boundless.ui.app.resources.moderation_filtered_by
import moe.boundless.ui.app.resources.moderation_has_gif
import moe.boundless.ui.app.resources.moderation_held
import moe.boundless.ui.app.resources.moderation_held_count
import moe.boundless.ui.app.resources.moderation_held_days
import moe.boundless.ui.app.resources.moderation_held_empty
import moe.boundless.ui.app.resources.moderation_held_empty_note
import moe.boundless.ui.app.resources.moderation_history_title
import moe.boundless.ui.app.resources.moderation_joined
import moe.boundless.ui.app.resources.moderation_length_1d
import moe.boundless.ui.app.resources.moderation_length_1h
import moe.boundless.ui.app.resources.moderation_length_1w
import moe.boundless.ui.app.resources.moderation_length_30d
import moe.boundless.ui.app.resources.moderation_length_3d
import moe.boundless.ui.app.resources.moderation_length_6h
import moe.boundless.ui.app.resources.moderation_length_hold
import moe.boundless.ui.app.resources.moderation_level
import moe.boundless.ui.app.resources.moderation_load_more
import moe.boundless.ui.app.resources.moderation_log_empty
import moe.boundless.ui.app.resources.moderation_month_note
import moe.boundless.ui.app.resources.moderation_month_title
import moe.boundless.ui.app.resources.moderation_most_recent
import moe.boundless.ui.app.resources.moderation_most_reported
import moe.boundless.ui.app.resources.moderation_mute
import moe.boundless.ui.app.resources.moderation_mute_ended
import moe.boundless.ui.app.resources.moderation_mute_message
import moe.boundless.ui.app.resources.moderation_mute_title
import moe.boundless.ui.app.resources.moderation_newest
import moe.boundless.ui.app.resources.moderation_no_body
import moe.boundless.ui.app.resources.moderation_no_reason
import moe.boundless.ui.app.resources.moderation_not_creator
import moe.boundless.ui.app.resources.moderation_not_creator_note
import moe.boundless.ui.app.resources.moderation_oldest
import moe.boundless.ui.app.resources.moderation_open
import moe.boundless.ui.app.resources.moderation_open_reports
import moe.boundless.ui.app.resources.moderation_reason
import moe.boundless.ui.app.resources.moderation_reason_line
import moe.boundless.ui.app.resources.moderation_recent_comments
import moe.boundless.ui.app.resources.moderation_refresh
import moe.boundless.ui.app.resources.moderation_release
import moe.boundless.ui.app.resources.moderation_release_message
import moe.boundless.ui.app.resources.moderation_release_title
import moe.boundless.ui.app.resources.moderation_remove
import moe.boundless.ui.app.resources.moderation_remove_and_clear
import moe.boundless.ui.app.resources.moderation_remove_avatar
import moe.boundless.ui.app.resources.moderation_remove_avatar_message
import moe.boundless.ui.app.resources.moderation_remove_avatar_title
import moe.boundless.ui.app.resources.moderation_remove_banner
import moe.boundless.ui.app.resources.moderation_remove_banner_message
import moe.boundless.ui.app.resources.moderation_remove_banner_title
import moe.boundless.ui.app.resources.moderation_remove_comment
import moe.boundless.ui.app.resources.moderation_remove_message
import moe.boundless.ui.app.resources.moderation_remove_title
import moe.boundless.ui.app.resources.moderation_removed
import moe.boundless.ui.app.resources.moderation_reported_by
import moe.boundless.ui.app.resources.moderation_reported_cleared
import moe.boundless.ui.app.resources.moderation_reported_count
import moe.boundless.ui.app.resources.moderation_reports_about
import moe.boundless.ui.app.resources.moderation_reports_by
import moe.boundless.ui.app.resources.moderation_reports_count
import moe.boundless.ui.app.resources.moderation_reports_empty
import moe.boundless.ui.app.resources.moderation_reports_empty_note
import moe.boundless.ui.app.resources.moderation_reports_total
import moe.boundless.ui.app.resources.moderation_retry
import moe.boundless.ui.app.resources.moderation_score
import moe.boundless.ui.app.resources.moderation_search_account
import moe.boundless.ui.app.resources.moderation_search_author
import moe.boundless.ui.app.resources.moderation_search_words
import moe.boundless.ui.app.resources.moderation_section_accounts
import moe.boundless.ui.app.resources.moderation_section_comments
import moe.boundless.ui.app.resources.moderation_section_held
import moe.boundless.ui.app.resources.moderation_section_log
import moe.boundless.ui.app.resources.moderation_section_overview
import moe.boundless.ui.app.resources.moderation_section_reports
import moe.boundless.ui.app.resources.moderation_section_standing
import moe.boundless.ui.app.resources.moderation_self_note
import moe.boundless.ui.app.resources.moderation_signed_out
import moe.boundless.ui.app.resources.moderation_signed_out_note
import moe.boundless.ui.app.resources.moderation_standing_banned
import moe.boundless.ui.app.resources.moderation_standing_counts
import moe.boundless.ui.app.resources.moderation_standing_empty
import moe.boundless.ui.app.resources.moderation_standing_expired
import moe.boundless.ui.app.resources.moderation_standing_good
import moe.boundless.ui.app.resources.moderation_standing_muted
import moe.boundless.ui.app.resources.moderation_standing_title
import moe.boundless.ui.app.resources.moderation_standing_unknown
import moe.boundless.ui.app.resources.moderation_stat_banned
import moe.boundless.ui.app.resources.moderation_stat_cleared
import moe.boundless.ui.app.resources.moderation_stat_lifted
import moe.boundless.ui.app.resources.moderation_stat_muted
import moe.boundless.ui.app.resources.moderation_stat_released
import moe.boundless.ui.app.resources.moderation_stat_removed
import moe.boundless.ui.app.resources.moderation_title
import moe.boundless.ui.app.resources.moderation_tool_animate
import moe.boundless.ui.app.resources.moderation_tool_animate_off
import moe.boundless.ui.app.resources.moderation_tool_animate_on
import moe.boundless.ui.app.resources.moderation_tool_private
import moe.boundless.ui.app.resources.moderation_tool_private_off
import moe.boundless.ui.app.resources.moderation_tool_private_on
import moe.boundless.ui.app.resources.moderation_tool_verified
import moe.boundless.ui.app.resources.moderation_tool_verified_off
import moe.boundless.ui.app.resources.moderation_tool_verified_on
import moe.boundless.ui.app.resources.moderation_tools_title
import moe.boundless.ui.app.resources.moderation_unban
import moe.boundless.ui.app.resources.moderation_unban_message
import moe.boundless.ui.app.resources.moderation_unban_title
import moe.boundless.ui.app.resources.moderation_unconfirmed
import moe.boundless.ui.app.resources.moderation_unknown_user
import moe.boundless.ui.app.resources.moderation_unmute
import moe.boundless.ui.app.resources.moderation_unmute_message
import moe.boundless.ui.app.resources.moderation_unmute_title
import moe.boundless.ui.app.resources.moderation_until
import moe.boundless.ui.app.resources.moderation_until_lifted
import moe.boundless.ui.app.resources.moderation_visible
import moe.boundless.ui.app.resources.moderation_waiting_banned
import moe.boundless.ui.app.resources.moderation_waiting_held
import moe.boundless.ui.app.resources.moderation_waiting_muted
import moe.boundless.ui.app.resources.moderation_waiting_reports
import moe.boundless.ui.app.resources.moderation_waiting_reports_note
import moe.boundless.ui.app.resources.moderation_waiting_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** A mute set this far ahead is meant to last until a moderator lifts it, as the website reads it. */
private const val TEN_YEARS_MS = 10L * 365 * 24 * 60 * 60 * 1000

/** How a status mark is tinted. */
private enum class Tone { Neutral, Good, Warn, Bad }

/** Times as the platform words them: each takes epoch milliseconds as text. A missing or zero time is an empty string. */
private class Fmt(
    private val relativeOf: (String) -> String,
    private val dateTimeOf: (String) -> String,
    private val dateOnlyOf: (String) -> String,
) {
    fun relative(millis: Long?): String = if (millis == null || millis <= 0) "" else relativeOf(millis.toString())

    fun dateTime(millis: Long?): String = if (millis == null || millis <= 0) "" else dateTimeOf(millis.toString())

    fun dateOnly(millis: Long?): String = if (millis == null || millis <= 0) "" else dateOnlyOf(millis.toString())
}

@OptIn(ExperimentalTime::class)
private fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

/** Whether a mute that ends at [millis] is still running. */
private fun isActive(millis: Long?): Boolean = millis != null && millis > nowMillis()

/** What a moderator asked for that needs a second look before it is sent. */
private sealed interface Ask {
    data class RemoveComment(
        val id: String,
        val snippet: String,
        val reported: Boolean,
    ) : Ask

    data class Release(
        val id: String,
        val snippet: String,
    ) : Ask

    data class ClearReports(
        val id: String,
        val count: Int,
    ) : Ask

    data class Mute(
        val id: String,
        val name: String,
    ) : Ask

    data class Ban(
        val id: String,
        val name: String,
    ) : Ask

    data class Unmute(
        val id: String,
        val name: String,
    ) : Ask

    data class Unban(
        val id: String,
        val name: String,
    ) : Ask

    data class EditBio(
        val username: String,
        val bio: String,
    ) : Ask

    data class RemoveAvatar(
        val username: String,
    ) : Ask

    data class RemoveBanner(
        val username: String,
    ) : Ask
}

/**
 * The creator's moderation panel in Mint: the parts of the website's creator panel behind a row of choices, and one account's page in a
 * sheet over them. [relative], [dateTime] and [dateOnly] word epoch milliseconds (as text) in the reader's locale.
 */
@Composable
public fun ModerationScreen(
    state: ModerationUiState,
    onEvent: (ModerationEvent) -> Unit,
    relative: (String) -> String,
    dateTime: (String) -> String,
    dateOnly: (String) -> String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val fmt = remember(relative, dateTime, dateOnly) { Fmt(relative, dateTime, dateOnly) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    Box(modifier.fillMaxSize()) {
        MintSettingsPage(stringResource(Res.string.moderation_title), onBack, Modifier, contentPadding, animate) {
            when (state.access) {
                ModerationAccess.Checking -> {
                    Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                }

                ModerationAccess.SignedOut -> {
                    Notice(stringResource(Res.string.moderation_signed_out), stringResource(Res.string.moderation_signed_out_note))
                }

                ModerationAccess.NotCreator -> {
                    Notice(stringResource(Res.string.moderation_not_creator), stringResource(Res.string.moderation_not_creator_note))
                }

                ModerationAccess.Creator -> {
                    Panel(state, onEvent, fmt) { ask = it }
                }
            }
        }
        val account = state.account
        if (account != null) {
            AccountSheet(account, state.busy, onEvent, fmt, animate) { ask = it }
        }
        val current = ask
        if (current != null) {
            key(current) { AskDialog(current, onEvent, { ask = null }, animate) }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(ModerationEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

@Composable
private fun Notice(
    title: String,
    note: String,
) {
    MintSection(title)
    MintBody(note, color = MintColors.Dim)
}

@Composable
private fun Panel(
    state: ModerationUiState,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    val overview = state.overview.overview
    Choose(
        ModerationSection.entries,
        state.section,
        { section ->
            val name = sectionLabel(section)
            val count =
                when (section) {
                    ModerationSection.Reports -> overview?.openReportedComments
                    ModerationSection.Held -> overview?.held
                    ModerationSection.Standing -> overview?.let { it.banned + it.muted }
                    else -> null
                }
            if (count != null && count > 0) "$name $count" else name
        },
        { send(ModerationEvent.Select(it)) },
        Modifier.padding(top = 8.dp),
        optionModifier = { Modifier.testTag("moderation_section_${it.name}") },
    )
    MintTextAction(
        stringResource(Res.string.moderation_refresh),
        { send(ModerationEvent.Refresh) },
        Modifier.testTag("moderation_refresh"),
        tone = MintTone.Dim,
    )
    val busy = state.busy
    when (state.section) {
        ModerationSection.Overview -> {
            OverviewSection(
                state.overview,
                { send(ModerationEvent.Select(it)) },
            ) { send(ModerationEvent.Refresh) }
        }

        ModerationSection.Reports -> {
            ReportsSection(state.reports, busy, send, fmt, ask)
        }

        ModerationSection.Held -> {
            HeldSection(state.held, busy, send, fmt, ask)
        }

        ModerationSection.Comments -> {
            CommentsSection(state.comments, busy, send, fmt, ask)
        }

        ModerationSection.Standing -> {
            StandingSection(state.standing, busy, send, fmt, ask)
        }

        ModerationSection.Log -> {
            LogSection(state.log, send, fmt)
        }

        ModerationSection.Accounts -> {
            AccountsSection(state.accounts, send, fmt)
        }
    }
}

// Labels

@Composable
private fun sectionLabel(section: ModerationSection): String =
    stringResource(
        when (section) {
            ModerationSection.Overview -> Res.string.moderation_section_overview
            ModerationSection.Reports -> Res.string.moderation_section_reports
            ModerationSection.Held -> Res.string.moderation_section_held
            ModerationSection.Comments -> Res.string.moderation_section_comments
            ModerationSection.Standing -> Res.string.moderation_section_standing
            ModerationSection.Log -> Res.string.moderation_section_log
            ModerationSection.Accounts -> Res.string.moderation_section_accounts
        },
    )

@Composable
private fun reportStatusLabel(status: ReportStatus): String =
    stringResource(
        when (status) {
            ReportStatus.Open -> Res.string.moderation_open
            ReportStatus.Resolved -> Res.string.moderation_cleared
            ReportStatus.All -> Res.string.moderation_all
        },
    )

@Composable
private fun reportSortLabel(sort: ReportSort): String =
    stringResource(if (sort == ReportSort.Recent) Res.string.moderation_most_recent else Res.string.moderation_most_reported)

@Composable
private fun commentStatusLabel(status: CommentStatus): String =
    stringResource(
        when (status) {
            CommentStatus.All -> Res.string.moderation_all
            CommentStatus.Visible -> Res.string.moderation_visible
            CommentStatus.Held -> Res.string.moderation_held
            CommentStatus.Removed -> Res.string.moderation_removed
            CommentStatus.Deleted -> Res.string.moderation_deleted
        },
    )

@Composable
private fun accountFilterLabel(filter: AccountFilter): String =
    stringResource(
        when (filter) {
            AccountFilter.All -> Res.string.moderation_all
            AccountFilter.Verified -> Res.string.moderation_filter_verified
            AccountFilter.Role -> Res.string.moderation_filter_role
            AccountFilter.Banned -> Res.string.moderation_filter_banned
            AccountFilter.Muted -> Res.string.moderation_filter_muted
            AccountFilter.Private -> Res.string.moderation_filter_private
            AccountFilter.Patreon -> Res.string.moderation_filter_patreon
        },
    )

@Composable
private fun accountSortLabel(sort: AccountSort): String =
    stringResource(
        when (sort) {
            AccountSort.Newest -> Res.string.moderation_newest
            AccountSort.Oldest -> Res.string.moderation_oldest
            AccountSort.Alphabetical -> Res.string.moderation_a_to_z
        },
    )

@Composable
private fun logActionLabel(action: LogAction): String =
    stringResource(
        when (action) {
            LogAction.RemoveComment -> Res.string.moderation_removed
            LogAction.ReleaseComment -> Res.string.moderation_action_released
            LogAction.ResolveReport -> Res.string.moderation_cleared
            LogAction.Mute -> Res.string.moderation_action_muted
            LogAction.Unmute -> Res.string.moderation_action_unmuted
            LogAction.Ban -> Res.string.moderation_action_banned
            LogAction.Unban -> Res.string.moderation_action_unbanned
        },
    )

@Composable
private fun lengthLabel(length: MuteLength): String =
    stringResource(
        when (length) {
            MuteLength.OneHour -> Res.string.moderation_length_1h
            MuteLength.SixHours -> Res.string.moderation_length_6h
            MuteLength.OneDay -> Res.string.moderation_length_1d
            MuteLength.ThreeDays -> Res.string.moderation_length_3d
            MuteLength.OneWeek -> Res.string.moderation_length_1w
            MuteLength.ThirtyDays -> Res.string.moderation_length_30d
            MuteLength.UntilLifted -> Res.string.moderation_length_hold
        },
    )

/** The end of a mute as a sentence: a date, or "Until it is lifted" for a hold. */
@Composable
private fun muteUntil(
    fmt: Fmt,
    millis: Long?,
): String {
    if (millis == null || millis <= 0) return ""
    if (millis - nowMillis() > TEN_YEARS_MS) return stringResource(Res.string.moderation_until_lifted)
    return stringResource(Res.string.moderation_until, fmt.dateTime(millis))
}

@Composable
private fun toneColor(
    tone: Tone,
    neutral: Color = MintColors.Dim,
): Color =
    when (tone) {
        Tone.Neutral -> neutral
        Tone.Good -> LocalMintAccent.current
        Tone.Warn -> MintColors.Gold
        Tone.Bad -> MintColors.ErrorInk
    }

private fun capitalised(text: String): String = text.replaceFirstChar { it.uppercase() }

// Building blocks

/** A queue item: a rule down its leading edge in the tone (red needs you, gold waits, accent is fine), its content beside it. */
@Composable
private fun RailItem(
    tone: Tone,
    content: @Composable ColumnScope.() -> Unit,
) {
    val color = toneColor(tone)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(color))
            Column(
                Modifier.weight(1f).padding(start = 14.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
        Hairline(Modifier.padding(top = 8.dp))
    }
}

/** [MintChoices] with labels that may read resources. */
@Composable
private fun <T> Choose(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionModifier: (T) -> Modifier = { Modifier },
) {
    val labels = options.map { label(it) }
    MintChoices(options, selected, { labels[options.indexOf(it)] }, onSelect, modifier, optionModifier)
}

/** Small marks in a wrapping row, each in mono caps tinted by its tone. */
@Composable
private fun Chips(chips: List<Pair<String, Tone>>) {
    if (chips.isEmpty()) return
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((text, tone) in chips) MonoLabel(text, color = toneColor(tone, neutral = MintColors.Body))
    }
}

/** One action of a card. */
private class Act(
    val text: String,
    val tone: MintTone = MintTone.Bone,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
private fun Actions(acts: List<Act>) {
    if (acts.isEmpty()) return
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        for (act in acts) MintTextAction(act.text, act.onClick, tone = act.tone, enabled = act.enabled)
    }
}

@Composable
private fun SearchField(
    placeholder: String,
    value: String,
    onChange: (String) -> Unit,
    onSearch: () -> Unit,
) {
    MintTextField(
        value,
        onChange,
        placeholder = placeholder,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Search,
            ),
        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    )
}

/** A list that grows page by page: [header] on top, then the loading, error or empty state, or the [rows], and Load more at the foot. */
@Composable
private fun Paged(
    phase: SectionPhase,
    error: String?,
    hasRows: Boolean,
    emptyTitle: String,
    emptyNote: String?,
    loadingMore: Boolean,
    hasMore: Boolean,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    header: @Composable () -> Unit,
    rows: @Composable () -> Unit,
) {
    header()
    when {
        phase == SectionPhase.Failed && !hasRows -> {
            Column(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                MintBody(error ?: stringResource(Res.string.moderation_failed), color = MintColors.ErrorInk)
                MintTextAction(stringResource(Res.string.moderation_retry), onRetry, tone = MintTone.Accent)
            }
        }

        phase == SectionPhase.Loading && !hasRows -> {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
        }

        !hasRows && phase == SectionPhase.Ready -> {
            Column(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                MintBody(emptyTitle, color = MintColors.Bone)
                if (emptyNote != null) MintBody(emptyNote, color = MintColors.Dim)
            }
        }

        else -> {
            rows()
        }
    }
    if (hasRows && (hasMore || loadingMore)) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            if (loadingMore) {
                MintSpinner()
            } else {
                MintTextAction(
                    stringResource(Res.string.moderation_load_more),
                    onLoadMore,
                    Modifier.testTag("moderation_load_more"),
                    tone = MintTone.Accent,
                )
            }
        }
    }
}

// Overview

@Composable
private fun OverviewSection(
    state: OverviewState,
    open: (ModerationSection) -> Unit,
    refresh: () -> Unit,
) {
    Paged(
        state.phase,
        state.error,
        state.overview != null,
        stringResource(Res.string.moderation_title),
        null,
        false,
        false,
        refresh,
        {},
        header = {},
    ) {
        state.overview?.let { Overview(it, open) }
    }
}

@Composable
private fun Overview(
    overview: PanelOverview,
    open: (ModerationSection) -> Unit,
) {
    MintSection(stringResource(Res.string.moderation_waiting_title))
    MintActionRow(
        stringResource(Res.string.moderation_waiting_reports),
        { open(ModerationSection.Reports) },
        Modifier.testTag("moderation_waiting_reports"),
        trailing = overview.openReportedComments.toString(),
        note = stringResource(Res.string.moderation_waiting_reports_note, overview.openReports ?: 0),
    )
    MintActionRow(
        stringResource(Res.string.moderation_waiting_held),
        { open(ModerationSection.Held) },
        trailing = (overview.held ?: 0).toString(),
    )
    MintActionRow(
        stringResource(Res.string.moderation_waiting_banned),
        { open(ModerationSection.Standing) },
        trailing = overview.banned.toString(),
    )
    MintActionRow(
        stringResource(Res.string.moderation_waiting_muted),
        { open(ModerationSection.Standing) },
        trailing = overview.muted.toString(),
    )
    MintActionRow(
        stringResource(Res.string.moderation_stat_lifted),
        { open(ModerationSection.Log) },
        trailing = overview.lifted.toString(),
    )
    MintSection(stringResource(Res.string.moderation_month_title))
    MintBody(stringResource(Res.string.moderation_month_note), color = MintColors.Dim)
    val lines =
        listOf(
            stringResource(Res.string.moderation_stat_removed) to overview.removed,
            stringResource(Res.string.moderation_stat_released) to overview.released,
            stringResource(Res.string.moderation_stat_cleared) to overview.cleared,
            stringResource(Res.string.moderation_stat_muted) to overview.mutes,
            stringResource(Res.string.moderation_stat_banned) to overview.bans,
            stringResource(Res.string.moderation_stat_lifted) to overview.lifted,
        )
    val busiest = maxOf(lines.maxOf { it.second }, 1)
    val accent = LocalMintAccent.current
    for ((label, count) in lines) {
        MintLineRow(label) { MonoLabel(count.toString(), color = MintColors.Bone) }
        Box(Modifier.fillMaxWidth().height(2.dp).background(MintColors.Line)) {
            Box(Modifier.fillMaxWidth(count.toFloat() / busiest).fillMaxHeight().background(accent))
        }
    }
}

// Comments and people

@Composable
private fun PersonLine(
    person: ModerationPerson,
    detail: String? = null,
    onTap: (() -> Unit)? = null,
) {
    val note =
        listOfNotNull(
            person.username.takeIf { it.isNotEmpty() }?.let { "@$it" },
            detail,
        ).filter { it.isNotEmpty() }.joinToString(" · ")
    if (onTap != null) {
        MintActionRow(person.displayName, onTap, note = note.ifEmpty { null })
    } else {
        MintLineRow(person.displayName, note = note.ifEmpty { null })
    }
}

/** The standing marks of an author: banned, muted, a role that is not the plain member, verified. */
@Composable
private fun StandingChips(standing: CommentStanding) {
    val role = standing.role?.takeIf { it.isNotEmpty() && it != "member" }
    val chips =
        buildList {
            if (standing.banned) add(stringResource(Res.string.moderation_chip_banned) to Tone.Bad)
            if (isActive(standing.mutedUntilMillis)) add(stringResource(Res.string.moderation_chip_muted) to Tone.Warn)
            if (role != null) add(capitalised(role) to Tone.Neutral)
            if (standing.verified) add(stringResource(Res.string.moderation_chip_verified) to Tone.Good)
        }
    Chips(chips)
}

private fun railTone(
    comment: ModeratedComment?,
    openCount: Int = 0,
): Tone {
    if (comment == null) return Tone.Neutral
    if (openCount > 0 || comment.openReportCount > 0) return Tone.Bad
    return when (comment.status) {
        "held" -> Tone.Warn
        "removed", "deleted" -> Tone.Neutral
        else -> Tone.Good
    }
}

private fun snippet(comment: ModeratedComment): String = (comment.body ?: "").replace("\n", " ").take(120)

/** A comment as a moderator reads it: who wrote it and where they stand, what it says, where it was posted and how it stands. */
@Composable
private fun CommentBlock(
    comment: ModeratedComment,
    fmt: Fmt,
    onOpenAccount: ((String) -> Unit)?,
) {
    val author = comment.author
    if (author != null) {
        PersonLine(author.person, fmt.relative(comment.createdAtMillis), onOpenAccount?.let { open -> { open(author.person.username) } })
        StandingChips(author)
    }
    MintBody("“" + (comment.body ?: stringResource(Res.string.moderation_no_body, comment.status)), color = MintColors.Bone)
    if (comment.gifUrl != null) MintBody(stringResource(Res.string.moderation_has_gif), color = MintColors.Dim)
    val where =
        listOfNotNull(comment.thread?.title, comment.chapterLabel, stringResource(Res.string.moderation_score, comment.score))
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
    MintBody(where, color = MintColors.Dim)
    val chips =
        buildList {
            when (comment.status) {
                "held" -> add(stringResource(Res.string.moderation_held) to Tone.Warn)
                "removed" -> add(stringResource(Res.string.moderation_removed) to Tone.Bad)
                "deleted" -> add(stringResource(Res.string.moderation_deleted) to Tone.Neutral)
            }
            if (comment.isSpoiler) add(stringResource(Res.string.moderation_chip_spoiler) to Tone.Neutral)
            if (comment.openReportCount > 0) add(stringResource(Res.string.moderation_open_reports, comment.openReportCount) to Tone.Bad)
        }
    Chips(chips)
}

/** What can be done about the author of a comment: mute or lift the mute, ban or lift the ban. */
@Composable
private fun authorActs(
    author: CommentStanding,
    busy: Set<String>,
    ask: (Ask) -> Unit,
): List<Act> {
    val id = author.person.id
    val name = author.person.displayName
    val working = id in busy
    return buildList {
        if (isActive(author.mutedUntilMillis)) {
            add(Act(stringResource(Res.string.moderation_unmute), enabled = !working) { ask(Ask.Unmute(id, name)) })
        } else {
            add(Act(stringResource(Res.string.moderation_mute), enabled = !working) { ask(Ask.Mute(id, name)) })
        }
        if (author.banned) {
            add(Act(stringResource(Res.string.moderation_unban), enabled = !working) { ask(Ask.Unban(id, name)) })
        } else {
            add(Act(stringResource(Res.string.moderation_ban), MintTone.Error, !working) { ask(Ask.Ban(id, name)) })
        }
    }
}

@Composable
private fun ReportLine(
    report: ReportEntry,
    busy: Boolean,
    fmt: Fmt,
    onDismiss: () -> Unit,
    onOpenAccount: (String) -> Unit,
) {
    MintBody(report.reason.ifEmpty { stringResource(Res.string.moderation_no_reason) }, color = MintColors.Bone)
    val by = report.reportedBy?.displayName ?: stringResource(Res.string.moderation_unknown_user)
    val whenText = fmt.relative(report.createdAtMillis)
    MintBody(
        if (report.resolvedAtMillis == null) {
            stringResource(Res.string.moderation_reported_by, by, whenText)
        } else {
            stringResource(Res.string.moderation_reported_cleared, by, whenText)
        },
        color = MintColors.Dim,
    )
    val person = report.reportedBy
    Actions(
        buildList {
            if (report.resolvedAtMillis ==
                null
            ) {
                add(Act(stringResource(Res.string.moderation_dismiss), enabled = !busy, onClick = onDismiss))
            }
            if (person != null) add(Act(person.displayName, MintTone.Dim) { onOpenAccount(person.username) })
        },
    )
}

@Composable
private fun ReportCard(
    group: ReportGroup,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    val open = { name: String -> send(ModerationEvent.OpenAccount(name)) }
    val comment = group.comment
    RailItem(railTone(comment, group.openCount)) {
        if (comment != null) {
            CommentBlock(comment, fmt, open)
        } else {
            MintBody(stringResource(Res.string.moderation_comment_gone), color = MintColors.Bone)
        }
        MintBody(stringResource(Res.string.moderation_reports_count, group.reportCount, group.openCount), color = MintColors.Bone)
        for (report in group.reports) {
            ReportLine(report, report.id in busy, fmt, { send(ModerationEvent.ResolveReport(report.id)) }, open)
        }
        if (comment != null) {
            val working = comment.id in busy
            val removable = comment.status != "removed" && comment.status != "deleted"
            Actions(
                buildList {
                    if (group.openCount > 0) {
                        add(
                            Act(
                                stringResource(Res.string.moderation_clear_reports),
                                enabled = !working,
                            ) { ask(Ask.ClearReports(comment.id, group.openCount)) },
                        )
                    }
                    if (removable) {
                        add(
                            Act(stringResource(Res.string.moderation_remove_comment), MintTone.Error, !working) {
                                ask(Ask.RemoveComment(comment.id, snippet(comment), group.openCount > 0))
                            },
                        )
                    }
                    comment.author?.let { addAll(authorActs(it, busy, ask)) }
                },
            )
        }
    }
}

@Composable
private fun HeldCard(
    held: HeldComment,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    val comment = held.comment
    val working = comment.id in busy
    RailItem(Tone.Warn) {
        CommentBlock(comment, fmt) { send(ModerationEvent.OpenAccount(it)) }
        MintBody(stringResource(Res.string.moderation_held_days, held.heldDays), color = MintColors.Dim)
        Actions(
            buildList {
                add(
                    Act(
                        stringResource(Res.string.moderation_release),
                        enabled = !working,
                    ) { ask(Ask.Release(comment.id, snippet(comment))) },
                )
                add(
                    Act(stringResource(Res.string.moderation_remove_comment), MintTone.Error, !working) {
                        ask(Ask.RemoveComment(comment.id, snippet(comment), false))
                    },
                )
                comment.author?.let { addAll(authorActs(it, busy, ask)) }
            },
        )
    }
}

/** One comment of the archive: the comment and, for one that can still change, Release or Remove. */
@Composable
private fun ArchiveCard(
    comment: ModeratedComment,
    busy: Set<String>,
    fmt: Fmt,
    ask: (Ask) -> Unit,
    onOpenAccount: ((String) -> Unit)?,
) {
    val working = comment.id in busy
    RailItem(railTone(comment)) {
        CommentBlock(comment, fmt, onOpenAccount)
        Actions(
            buildList {
                if (comment.status == "held") {
                    add(
                        Act(
                            stringResource(Res.string.moderation_release),
                            enabled = !working,
                        ) { ask(Ask.Release(comment.id, snippet(comment))) },
                    )
                }
                if (comment.status == "visible" || comment.status == "held") {
                    add(
                        Act(stringResource(Res.string.moderation_remove_comment), MintTone.Error, !working) {
                            ask(Ask.RemoveComment(comment.id, snippet(comment), comment.openReportCount > 0))
                        },
                    )
                }
            },
        )
    }
}

// Reports, held, comments

@Composable
private fun ReportsSection(
    state: ReportsState,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    Paged(
        state.phase,
        state.error,
        state.groups.isNotEmpty(),
        stringResource(Res.string.moderation_reports_empty),
        stringResource(Res.string.moderation_reports_empty_note),
        state.loadingMore,
        state.hasMore,
        { send(ModerationEvent.Refresh) },
        { send(ModerationEvent.LoadMore) },
        header = {
            Choose(ReportStatus.entries, state.status, {
                reportStatusLabel(it)
            }, { send(ModerationEvent.SetReportStatus(it)) }, Modifier.padding(top = 4.dp))
            Choose(ReportSort.entries, state.sort, { reportSortLabel(it) }, { send(ModerationEvent.SetReportSort(it)) })
            if (state.total > 0) MintBody(stringResource(Res.string.moderation_reported_count, state.total), color = MintColors.Dim)
        },
    ) {
        for (group in state.groups) ReportCard(group, busy, send, fmt, ask)
    }
}

@Composable
private fun HeldSection(
    state: HeldState,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    Paged(
        state.phase,
        state.error,
        state.rows.isNotEmpty(),
        stringResource(Res.string.moderation_held_empty),
        stringResource(Res.string.moderation_held_empty_note),
        state.loadingMore,
        state.hasMore,
        { send(ModerationEvent.Refresh) },
        { send(ModerationEvent.LoadMore) },
        header = {
            Choose(
                HeldSort.entries,
                state.sort,
                { stringResource(if (it == HeldSort.Oldest) Res.string.moderation_oldest else Res.string.moderation_newest) },
                { send(ModerationEvent.SetHeldSort(it)) },
                Modifier.padding(top = 4.dp),
            )
            if (state.total > 0) MintBody(stringResource(Res.string.moderation_held_count, state.total), color = MintColors.Dim)
        },
    ) {
        for (held in state.rows) HeldCard(held, busy, send, fmt, ask)
    }
}

@Composable
private fun CommentsSection(
    state: CommentsState,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    var query by remember { mutableStateOf(state.query) }
    var user by remember { mutableStateOf(state.username) }
    val search = { send(ModerationEvent.SearchComments(query, user)) }
    Paged(
        state.phase,
        state.error,
        state.rows.isNotEmpty(),
        stringResource(Res.string.moderation_comments_empty),
        stringResource(Res.string.moderation_comments_empty_note),
        state.loadingMore,
        state.hasMore,
        { send(ModerationEvent.Refresh) },
        { send(ModerationEvent.LoadMore) },
        header = {
            SearchField(stringResource(Res.string.moderation_search_words), query, { query = it }, search)
            SearchField(stringResource(Res.string.moderation_search_author), user, { user = it }, search)
            Choose(
                CommentStatus.entries,
                state.status,
                { status ->
                    val name = commentStatusLabel(status)
                    val counts = state.counts
                    if (counts == null) {
                        name
                    } else {
                        val count =
                            when (status) {
                                CommentStatus.Visible -> counts.visible
                                CommentStatus.Held -> counts.held
                                CommentStatus.Removed -> counts.removed
                                CommentStatus.Deleted -> counts.deleted
                                CommentStatus.All -> counts.all
                            }
                        "$name $count"
                    }
                },
                { send(ModerationEvent.SetCommentStatus(it)) },
                Modifier.padding(top = 8.dp),
            )
            state.author?.let { MintBody(stringResource(Res.string.moderation_filtered_by, it.displayName), color = MintColors.Dim) }
        },
    ) {
        for (comment in state.rows) ArchiveCard(comment, busy, fmt, ask) { send(ModerationEvent.OpenAccount(it)) }
    }
}

// Standing

@Composable
private fun StandingSection(
    state: StandingState,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    val standing = state.standing
    Paged(
        state.phase,
        state.error,
        standing != null,
        stringResource(Res.string.moderation_standing_empty),
        null,
        false,
        false,
        { send(ModerationEvent.Refresh) },
        {},
        header = { ApplyStanding(busy, send) },
    ) {
        if (standing != null) {
            if (standing.banned.isEmpty() && standing.muted.isEmpty() && standing.expired.isEmpty()) {
                MintBody(stringResource(Res.string.moderation_standing_empty), color = MintColors.Bone)
            }
            StandingGroup(
                stringResource(Res.string.moderation_standing_banned, standing.banned.size),
                standing.banned,
                Kind.Banned,
                busy,
                send,
                fmt,
                ask,
            )
            StandingGroup(
                stringResource(Res.string.moderation_standing_muted, standing.muted.size),
                standing.muted,
                Kind.Muted,
                busy,
                send,
                fmt,
                ask,
            )
            StandingGroup(
                stringResource(Res.string.moderation_standing_expired, standing.expired.size),
                standing.expired,
                Kind.Expired,
                busy,
                send,
                fmt,
                ask,
            )
        }
    }
}

private enum class Kind { Banned, Muted, Expired }

@Composable
private fun StandingGroup(
    title: String,
    entries: List<StandingEntry>,
    kind: Kind,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    if (entries.isEmpty()) return
    MintSection(title)
    for (entry in entries) {
        val person = entry.account.person
        val working = person.id in busy
        RailItem(
            when (kind) {
                Kind.Banned -> Tone.Bad
                Kind.Muted -> Tone.Warn
                Kind.Expired -> Tone.Neutral
            },
        ) {
            PersonLine(person, onTap = { send(ModerationEvent.OpenAccount(person.username)) })
            val line =
                when (kind) {
                    Kind.Banned -> entry.sinceMillis?.let { stringResource(Res.string.moderation_banned_since, fmt.dateOnly(it)) }
                    Kind.Muted -> muteUntil(fmt, entry.untilMillis)
                    Kind.Expired -> entry.untilMillis?.let { stringResource(Res.string.moderation_mute_ended, fmt.dateOnly(it)) }
                }
            if (!line.isNullOrEmpty()) MintBody(line, color = MintColors.Bone)
            entry.reason?.takeIf { it.isNotEmpty() }?.let {
                MintBody(
                    stringResource(Res.string.moderation_reason_line, it),
                    color = MintColors.Dim,
                )
            }
            entry.moderator?.let { MintBody(stringResource(Res.string.moderation_by, it.displayName), color = MintColors.Dim) }
            Actions(
                listOf(
                    if (kind == Kind.Banned) {
                        Act(
                            stringResource(Res.string.moderation_unban),
                            enabled = !working,
                        ) { ask(Ask.Unban(person.id, person.displayName)) }
                    } else {
                        Act(
                            stringResource(Res.string.moderation_unmute),
                            enabled = !working,
                        ) { ask(Ask.Unmute(person.id, person.displayName)) }
                    },
                ),
            )
        }
    }
}

/** The Standing form of the website: type an account, pick Mute or Ban and how long, and apply. */
@Composable
private fun ApplyStanding(
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var ban by remember { mutableStateOf(false) }
    var length by remember { mutableStateOf(MuteLength.OneDay) }
    var reason by remember { mutableStateOf("") }
    val typed = username.trim().replace("@", "")
    MintSection(stringResource(Res.string.moderation_apply_title))
    MintBody(stringResource(Res.string.moderation_apply_note), color = MintColors.Dim)
    MintTextField(
        username,
        { username = it },
        placeholder = stringResource(Res.string.moderation_apply_username),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        fieldModifier = Modifier.testTag("moderation_apply_username"),
    )
    Choose(
        listOf(false, true),
        ban,
        { stringResource(if (it) Res.string.moderation_ban else Res.string.moderation_mute) },
        { ban = it },
        Modifier.padding(top = 6.dp),
    )
    if (!ban) Choose(MuteLength.entries, length, { lengthLabel(it) }, { length = it })
    MintTextField(reason, { reason = it }, placeholder = stringResource(Res.string.moderation_reason), singleLine = false)
    MintTextAction(
        stringResource(if (ban) Res.string.moderation_ban else Res.string.moderation_mute),
        {
            send(ModerationEvent.ApplyStanding(typed, ban, length, reason.trim()))
            username = ""
            reason = ""
        },
        Modifier.testTag("moderation_apply"),
        tone = if (ban) MintTone.Error else MintTone.Accent,
        enabled = typed.isNotEmpty() && typed !in busy,
    )
}

// Log

@Composable
private fun logTone(action: String): Tone =
    when (action) {
        "remove_comment", "ban" -> Tone.Bad
        "mute" -> Tone.Warn
        "release_comment", "unmute", "unban" -> Tone.Good
        else -> Tone.Neutral
    }

@Composable
private fun LogSection(
    state: LogState,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
) {
    var user by remember { mutableStateOf(state.username) }
    Paged(
        state.phase,
        state.error,
        state.rows.isNotEmpty(),
        stringResource(Res.string.moderation_log_empty),
        null,
        state.loadingMore,
        state.hasMore,
        { send(ModerationEvent.Refresh) },
        { send(ModerationEvent.LoadMore) },
        header = {
            SearchField(stringResource(Res.string.moderation_search_account), user, { user = it }) { send(ModerationEvent.SearchLog(user)) }
            Choose(
                listOf<LogAction?>(null) + LogAction.entries,
                state.action,
                { action ->
                    val name = if (action == null) stringResource(Res.string.moderation_all) else logActionLabel(action)
                    val count = state.counts[action?.key ?: "all"]
                    if (count == null) name else "$name $count"
                },
                { send(ModerationEvent.SetLogAction(it)) },
                Modifier.padding(top = 8.dp),
            )
        },
    ) {
        for (entry in state.rows) LogCard(entry, fmt) { send(ModerationEvent.OpenAccount(it)) }
    }
}

/** One line of the moderation log: what was done, to whom, by whom, why and when. */
@Composable
private fun LogCard(
    entry: LogEntry,
    fmt: Fmt,
    onOpenAccount: (String) -> Unit,
) {
    val tone = logTone(entry.action)
    RailItem(tone) {
        Chips(listOf(entry.label to tone))
        MintBody(fmt.relative(entry.createdAtMillis), color = MintColors.Dim)
        entry.target?.let { target -> PersonLine(target, onTap = { onOpenAccount(target.username) }) }
        entry.moderator?.let { MintBody(stringResource(Res.string.moderation_by, it.displayName), color = MintColors.Dim) }
        entry.reason?.takeIf { it.isNotEmpty() }?.let {
            MintBody(
                stringResource(Res.string.moderation_reason_line, it),
                color = MintColors.Bone,
            )
        }
        val subject = entry.comment
        val report = entry.report
        if (subject != null) {
            MintBody(subject.body ?: stringResource(Res.string.moderation_no_body, subject.status), color = MintColors.Dim)
            subject.threadTitle?.let { MintBody(it, color = MintColors.Dim) }
        } else if (report != null) {
            MintBody(report.reason, color = MintColors.Dim)
        }
    }
}

// Accounts

@Composable
private fun AccountsSection(
    state: AccountsState,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
) {
    var query by remember { mutableStateOf(state.query) }
    Paged(
        state.phase,
        state.error,
        state.rows.isNotEmpty(),
        stringResource(Res.string.moderation_accounts_empty),
        null,
        state.loadingMore,
        state.hasMore,
        { send(ModerationEvent.Refresh) },
        { send(ModerationEvent.LoadMore) },
        header = {
            SearchField(
                stringResource(Res.string.moderation_search_account),
                query,
                { query = it },
            ) { send(ModerationEvent.SearchAccounts(query)) }
            Choose(
                AccountFilter.entries,
                state.filter,
                { accountFilterLabel(it) },
                { send(ModerationEvent.SetAccountFilter(it)) },
                Modifier.padding(top = 8.dp),
            )
            Choose(AccountSort.entries, state.sort, { accountSortLabel(it) }, { send(ModerationEvent.SetAccountSort(it)) })
            if (state.total > 0) MintBody(stringResource(Res.string.moderation_accounts_count, state.total), color = MintColors.Dim)
        },
    ) {
        for (row in state.rows) AccountCard(row, fmt) { send(ModerationEvent.OpenAccount(row.person.username)) }
    }
}

/** One row of the accounts list. */
@Composable
private fun AccountCard(
    row: AccountRow,
    fmt: Fmt,
    onOpen: () -> Unit,
) {
    val muted = isActive(row.mutedUntilMillis)
    val tone =
        when {
            row.banned -> Tone.Bad
            muted -> Tone.Warn
            row.verified -> Tone.Good
            else -> Tone.Neutral
        }
    RailItem(tone) {
        PersonLine(row.person, stringResource(Res.string.moderation_joined, fmt.dateOnly(row.createdAtMillis)), onOpen)
        val role = row.role?.takeIf { it.isNotEmpty() && it != "member" }
        Chips(
            buildList {
                if (role != null) add(capitalised(role) to Tone.Neutral)
                if (row.verified) add(stringResource(Res.string.moderation_chip_verified) to Tone.Good)
                if (row.isPrivate) add(stringResource(Res.string.moderation_chip_private) to Tone.Neutral)
                if (row.banned) add(stringResource(Res.string.moderation_chip_banned) to Tone.Bad)
                if (muted) add(stringResource(Res.string.moderation_chip_muted) to Tone.Warn)
            },
        )
    }
}

// Account sheet

/** One account's page, over the panel: who they are, where they stand, the tools a moderator has for the profile, and what was done. */
@Composable
private fun AccountSheet(
    panel: AccountPanelState,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    animate: Boolean,
    ask: (Ask) -> Unit,
) {
    MintSheet(
        { send(ModerationEvent.CloseAccount) },
        title = "@${panel.username}",
        doneLabel = stringResource(Res.string.moderation_close),
        animate = animate,
    ) {
        val detail = panel.detail
        if (detail != null) {
            AccountContent(detail, busy, send, fmt, ask)
        } else if (panel.phase == SectionPhase.Failed) {
            Column(Modifier.fillMaxWidth().padding(vertical = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                MintBody(panel.error ?: stringResource(Res.string.moderation_failed), color = MintColors.ErrorInk)
                MintTextAction(
                    stringResource(Res.string.moderation_retry),
                    { send(ModerationEvent.OpenAccount(panel.username)) },
                    tone = MintTone.Accent,
                )
            }
        } else {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
        }
    }
}

@Composable
private fun AccountContent(
    detail: AccountDetail,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    Who(detail, fmt)
    StandingBlock(detail, busy, fmt, ask)
    Tools(detail, busy, send, ask)
    val standing = detail.standing
    if (standing != null && standing.lastActions.isNotEmpty()) {
        MintSection(stringResource(Res.string.moderation_history_title))
        for (event in standing.lastActions) {
            RailItem(logTone(event.action)) {
                Chips(listOf(event.label to logTone(event.action)))
                MintBody(fmt.relative(event.createdAtMillis), color = MintColors.Dim)
                event.reason?.takeIf { it.isNotEmpty() }?.let {
                    MintBody(
                        stringResource(Res.string.moderation_reason_line, it),
                        color = MintColors.Bone,
                    )
                }
                event.moderator?.let { MintBody(stringResource(Res.string.moderation_by, it.displayName), color = MintColors.Dim) }
            }
        }
    }
    Reports(stringResource(Res.string.moderation_reports_about), detail.reportsAbout, fmt) { send(ModerationEvent.OpenAccount(it)) }
    Reports(stringResource(Res.string.moderation_reports_by), detail.reportsBy, fmt) { send(ModerationEvent.OpenAccount(it)) }
    if (detail.recentComments.isNotEmpty()) {
        MintSection(stringResource(Res.string.moderation_recent_comments))
        for (comment in detail.recentComments) ArchiveCard(comment, busy, fmt, ask, null)
    }
}

@Composable
private fun Who(
    detail: AccountDetail,
    fmt: Fmt,
) {
    MintLineRow(detail.person.displayName, note = "@${detail.person.username}")
    val label = detail.roleLabel
    Chips(
        buildList {
            if (label != null && detail.role != "member" && label.isNotEmpty()) add(label to Tone.Neutral)
            if (detail.verified) add(stringResource(Res.string.moderation_chip_verified) to Tone.Good)
            if (detail.isPrivate) add(stringResource(Res.string.moderation_chip_private) to Tone.Neutral)
            if (detail.isSelf) add(stringResource(Res.string.moderation_chip_you) to Tone.Neutral)
            detail.level?.let { add(stringResource(Res.string.moderation_level, it) to Tone.Neutral) }
        },
    )
    // Where they stand: accent when in good standing, gold while muted, red while banned.
    val standing = detail.standing
    val banned = standing?.banned == true
    val muted = standing?.mutedNow == true
    val tone =
        if (banned) {
            Tone.Bad
        } else if (muted) {
            Tone.Warn
        } else {
            Tone.Good
        }
    val text =
        if (banned) {
            stringResource(Res.string.moderation_banned_since, fmt.dateOnly(standing.bannedSinceMillis))
        } else if (muted) {
            muteUntil(fmt, standing.mutedUntilMillis)
        } else {
            stringResource(Res.string.moderation_standing_good)
        }
    MonoLabel(text, Modifier.padding(top = 6.dp), toneColor(tone))
    if (detail.bio.isNotEmpty()) MintBody("“" + detail.bio, Modifier.padding(top = 6.dp), MintColors.Bone)
    Fact(stringResource(Res.string.moderation_fact_joined), fmt.dateOnly(detail.createdAtMillis))
    detail.email?.let { email ->
        val note = if (detail.emailConfirmed == false) " (${stringResource(Res.string.moderation_unconfirmed)})" else ""
        Fact(stringResource(Res.string.moderation_fact_email), email + note)
    }
    Fact(stringResource(Res.string.moderation_fact_last_sign_in), fmt.dateTime(detail.lastSignInMillis))
    detail.commentCounts?.let {
        Fact(
            stringResource(Res.string.moderation_fact_comments),
            stringResource(Res.string.moderation_comment_counts, it.all, it.visible, it.held, it.removed),
        )
    }
}

@Composable
private fun Fact(
    label: String,
    value: String,
) {
    if (value.isNotEmpty()) MintLineRow(label, note = value)
}

@Composable
private fun StandingBlock(
    detail: AccountDetail,
    busy: Set<String>,
    fmt: Fmt,
    ask: (Ask) -> Unit,
) {
    val id = detail.person.id
    val name = detail.person.displayName
    val working = id in busy
    val standing = detail.standing
    MintSection(stringResource(Res.string.moderation_standing_title))
    if (standing != null) {
        if (standing.banned && !standing.banReason.isNullOrEmpty()) {
            MintBody(stringResource(Res.string.moderation_reason_line, standing.banReason.orEmpty()), color = MintColors.Dim)
        }
        MintBody(
            stringResource(
                Res.string.moderation_standing_counts,
                standing.removed,
                standing.released,
                standing.cleared,
                standing.muted,
                standing.bannedCount,
            ),
            color = MintColors.Dim,
        )
    } else {
        MintBody(stringResource(Res.string.moderation_standing_unknown), color = MintColors.Dim)
    }
    if (detail.isSelf) {
        MintBody(stringResource(Res.string.moderation_self_note), color = MintColors.Dim)
    } else {
        Actions(
            listOf(
                if (standing?.mutedNow == true) {
                    Act(stringResource(Res.string.moderation_unmute), enabled = !working) { ask(Ask.Unmute(id, name)) }
                } else {
                    Act(stringResource(Res.string.moderation_mute), enabled = !working) { ask(Ask.Mute(id, name)) }
                },
                if (standing?.banned == true) {
                    Act(stringResource(Res.string.moderation_unban), enabled = !working) { ask(Ask.Unban(id, name)) }
                } else {
                    Act(stringResource(Res.string.moderation_ban), MintTone.Error, !working) { ask(Ask.Ban(id, name)) }
                },
            ),
        )
    }
}

@Composable
private fun Tools(
    detail: AccountDetail,
    busy: Set<String>,
    send: (ModerationEvent) -> Unit,
    ask: (Ask) -> Unit,
) {
    val username = detail.person.username
    val working = username in busy
    MintSection(stringResource(Res.string.moderation_tools_title))
    MintToggleRow(
        stringResource(Res.string.moderation_tool_verified),
        detail.verified,
        { if (!working) send(ModerationEvent.SetVerified(username, it)) },
        Modifier.testTag("moderation_verified"),
        note = stringResource(if (detail.verified) Res.string.moderation_tool_verified_on else Res.string.moderation_tool_verified_off),
    )
    MintToggleRow(
        stringResource(Res.string.moderation_tool_private),
        detail.isPrivate,
        { if (!working) send(ModerationEvent.SetPrivate(username, it)) },
        Modifier.testTag("moderation_private"),
        note = stringResource(if (detail.isPrivate) Res.string.moderation_tool_private_on else Res.string.moderation_tool_private_off),
    )
    MintToggleRow(
        stringResource(Res.string.moderation_tool_animate),
        detail.canAnimate,
        { if (!working) send(ModerationEvent.SetCanAnimate(username, it)) },
        Modifier.testTag("moderation_animate"),
        note = stringResource(if (detail.canAnimate) Res.string.moderation_tool_animate_on else Res.string.moderation_tool_animate_off),
    )
    Actions(
        listOf(
            Act(stringResource(Res.string.moderation_edit_bio), enabled = !working) { ask(Ask.EditBio(username, detail.bio)) },
            Act(stringResource(Res.string.moderation_remove_avatar), MintTone.Error, !working && !detail.person.avatarUrl.isNullOrEmpty()) {
                ask(Ask.RemoveAvatar(username))
            },
            Act(stringResource(Res.string.moderation_remove_banner), MintTone.Error, !working && !detail.bannerUrl.isNullOrEmpty()) {
                ask(Ask.RemoveBanner(username))
            },
        ),
    )
}

@Composable
private fun Reports(
    title: String,
    summary: ReportSummary,
    fmt: Fmt,
    onOpenAccount: (String) -> Unit,
) {
    MintSection(title)
    MintBody(stringResource(Res.string.moderation_reports_total, summary.total, summary.open), color = MintColors.Dim)
    for (report in summary.rows) {
        RailItem(Tone.Neutral) {
            MintBody(report.reason.ifEmpty { stringResource(Res.string.moderation_no_reason) }, color = MintColors.Bone)
            report.comment?.let { MintBody(it.body ?: stringResource(Res.string.moderation_no_body, it.status), color = MintColors.Dim) }
            report.reportedBy?.let { by ->
                MintTextAction(
                    stringResource(Res.string.moderation_reported_by, by.displayName, fmt.relative(report.createdAtMillis)),
                    { onOpenAccount(by.username) },
                    tone = MintTone.Dim,
                )
            }
        }
    }
}

// Asks

/** The dialog for one ask. Confirming sends the event it makes and closes; cancelling closes and sends nothing. */
@Composable
private fun AskDialog(
    ask: Ask,
    send: (ModerationEvent) -> Unit,
    dismiss: () -> Unit,
    animate: Boolean,
) {
    var reason by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(true) }
    var length by remember { mutableStateOf(MuteLength.OneDay) }
    var bio by remember { mutableStateOf((ask as? Ask.EditBio)?.bio.orEmpty()) }
    val title: String
    val message: String
    var confirm: String
    var destructive = false
    when (ask) {
        is Ask.RemoveComment -> {
            title = stringResource(Res.string.moderation_remove_title)
            message = stringResource(Res.string.moderation_remove_message, ask.snippet)
            confirm = stringResource(Res.string.moderation_remove)
            destructive = true
        }

        is Ask.Release -> {
            title = stringResource(Res.string.moderation_release_title)
            message = stringResource(Res.string.moderation_release_message, ask.snippet)
            confirm = stringResource(Res.string.moderation_release)
        }

        is Ask.ClearReports -> {
            title = stringResource(Res.string.moderation_clear_title)
            message = stringResource(Res.string.moderation_clear_message, ask.count)
            confirm = stringResource(Res.string.moderation_clear)
        }

        is Ask.Mute -> {
            title = stringResource(Res.string.moderation_mute_title, ask.name)
            message = stringResource(Res.string.moderation_mute_message)
            confirm = stringResource(Res.string.moderation_mute)
        }

        is Ask.Ban -> {
            title = stringResource(Res.string.moderation_ban_title, ask.name)
            message = stringResource(Res.string.moderation_ban_message)
            confirm = stringResource(Res.string.moderation_ban)
            destructive = true
        }

        is Ask.Unmute -> {
            title = stringResource(Res.string.moderation_unmute_title, ask.name)
            message = stringResource(Res.string.moderation_unmute_message)
            confirm = stringResource(Res.string.moderation_unmute)
        }

        is Ask.Unban -> {
            title = stringResource(Res.string.moderation_unban_title, ask.name)
            message = stringResource(Res.string.moderation_unban_message)
            confirm = stringResource(Res.string.moderation_unban)
        }

        is Ask.EditBio -> {
            title = stringResource(Res.string.moderation_bio_title)
            message = stringResource(Res.string.moderation_bio_message)
            confirm =
                if (bio.isBlank()) stringResource(Res.string.moderation_bio_clear) else stringResource(Res.string.moderation_bio_save)
        }

        is Ask.RemoveAvatar -> {
            title = stringResource(Res.string.moderation_remove_avatar_title)
            message = stringResource(Res.string.moderation_remove_avatar_message)
            confirm = stringResource(Res.string.moderation_remove)
            destructive = true
        }

        is Ask.RemoveBanner -> {
            title = stringResource(Res.string.moderation_remove_banner_title)
            message = stringResource(Res.string.moderation_remove_banner_message)
            confirm = stringResource(Res.string.moderation_remove)
            destructive = true
        }
    }
    val takesReason = ask is Ask.RemoveComment || ask is Ask.Release || ask is Ask.Mute || ask is Ask.Ban
    MintDialog(
        title,
        dismiss,
        message = message,
        animate = animate,
        content = {
            if (ask is Ask.Mute) Choose(MuteLength.entries, length, { lengthLabel(it) }, { length = it }, Modifier.padding(top = 4.dp))
            if (takesReason) {
                MintTextField(reason, { reason = it }, placeholder = stringResource(Res.string.moderation_reason), singleLine = false)
            }
            if (ask is Ask.EditBio) {
                MintTextField(
                    bio,
                    { bio = it },
                    singleLine = false,
                    fieldModifier = Modifier.testTag("moderation_bio_field"),
                )
            }
            if (ask is Ask.RemoveComment && ask.reported) {
                MintCheckRow(stringResource(Res.string.moderation_remove_and_clear), clear, { clear = it })
            }
        },
    ) {
        MintTextAction(stringResource(Res.string.moderation_cancel), dismiss)
        MintTextAction(
            confirm,
            {
                val text = reason.trim()
                when (ask) {
                    is Ask.RemoveComment -> send(ModerationEvent.RemoveComment(ask.id, text, clear && ask.reported))
                    is Ask.Release -> send(ModerationEvent.ReleaseComment(ask.id, text))
                    is Ask.ClearReports -> send(ModerationEvent.ClearReports(ask.id))
                    is Ask.Mute -> send(ModerationEvent.Mute(ask.id, length, text))
                    is Ask.Ban -> send(ModerationEvent.Ban(ask.id, text))
                    is Ask.Unmute -> send(ModerationEvent.Unmute(ask.id))
                    is Ask.Unban -> send(ModerationEvent.Unban(ask.id))
                    is Ask.EditBio -> send(ModerationEvent.SetBio(ask.username, bio.trim()))
                    is Ask.RemoveAvatar -> send(ModerationEvent.RemoveAvatar(ask.username))
                    is Ask.RemoveBanner -> send(ModerationEvent.RemoveBanner(ask.username))
                }
                dismiss()
            },
            Modifier.testTag("moderation_confirm"),
            tone = if (destructive) MintTone.Error else MintTone.Accent,
        )
    }
}
