package moe.boundless.feature.settings.moderation

import moe.boundless.core.common.UserMessage
import moe.boundless.data.moderation.AccountDetail
import moe.boundless.data.moderation.AccountFilter
import moe.boundless.data.moderation.AccountRow
import moe.boundless.data.moderation.AccountSort
import moe.boundless.data.moderation.CommentStatus
import moe.boundless.data.moderation.HeldComment
import moe.boundless.data.moderation.HeldSort
import moe.boundless.data.moderation.LogAction
import moe.boundless.data.moderation.LogEntry
import moe.boundless.data.moderation.ModeratedComment
import moe.boundless.data.moderation.ModerationPerson
import moe.boundless.data.moderation.MuteLength
import moe.boundless.data.moderation.PanelOverview
import moe.boundless.data.moderation.ReportGroup
import moe.boundless.data.moderation.ReportSort
import moe.boundless.data.moderation.ReportStatus
import moe.boundless.data.moderation.Standing
import moe.boundless.data.moderation.StatusCounts

/** The parts of the panel, in the order of the website's rail. */
public enum class ModerationSection {
    Overview,
    Reports,
    Held,
    Comments,
    Standing,
    Log,
    Accounts,
}

/** Whether this account may open the panel. Only the creator may; the server says 404 to anyone else. */
public enum class ModerationAccess {
    /** The profile has not answered yet. */
    Checking,
    SignedOut,
    NotCreator,
    Creator,
}

/** Where a part of the panel is in loading what it shows. */
public enum class SectionPhase {
    /** Never opened, or made stale by an action: it reads again when it is next shown. */
    Idle,
    Loading,
    Ready,
    Failed,
}

/** The front page: what waits for a moderator and what the last thirty days did. */
public data class OverviewState(
    val overview: PanelOverview? = null,
    val phase: SectionPhase = SectionPhase.Idle,
    val error: String? = null,
)

/** The report queue, one group for each reported comment. [page] is the last page read; More reads the next. */
public data class ReportsState(
    val status: ReportStatus = ReportStatus.Open,
    val sort: ReportSort = ReportSort.Recent,
    val groups: List<ReportGroup> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val pageCount: Int = 1,
    val phase: SectionPhase = SectionPhase.Idle,
    val loadingMore: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean get() = page in 1 until pageCount
}

/** The comments the profanity filter held back. */
public data class HeldState(
    val sort: HeldSort = HeldSort.Oldest,
    val rows: List<HeldComment> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val pageCount: Int = 1,
    val phase: SectionPhase = SectionPhase.Idle,
    val loadingMore: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean get() = page in 1 until pageCount
}

/** The archive of every comment. */
public data class CommentsState(
    val status: CommentStatus = CommentStatus.All,
    val query: String = "",
    val username: String = "",
    val rows: List<ModeratedComment> = emptyList(),
    val counts: StatusCounts? = null,
    val author: ModerationPerson? = null,
    val total: Int = 0,
    val page: Int = 0,
    val pageCount: Int = 1,
    val phase: SectionPhase = SectionPhase.Idle,
    val loadingMore: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean get() = page in 1 until pageCount
}

/** Who stands muted or banned from commenting. */
public data class StandingState(
    val standing: Standing? = null,
    val phase: SectionPhase = SectionPhase.Idle,
    val error: String? = null,
)

/** The moderation log. A null [action] is every action. */
public data class LogState(
    val action: LogAction? = null,
    val username: String = "",
    val rows: List<LogEntry> = emptyList(),
    val counts: Map<String, Int> = emptyMap(),
    val total: Int = 0,
    val page: Int = 0,
    val pageCount: Int = 1,
    val phase: SectionPhase = SectionPhase.Idle,
    val loadingMore: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean get() = page in 1 until pageCount
}

/** The accounts of the site. */
public data class AccountsState(
    val query: String = "",
    val filter: AccountFilter = AccountFilter.All,
    val sort: AccountSort = AccountSort.Newest,
    val rows: List<AccountRow> = emptyList(),
    val total: Int = 0,
    val page: Int = 0,
    val pageCount: Int = 1,
    val phase: SectionPhase = SectionPhase.Idle,
    val loadingMore: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean get() = page in 1 until pageCount
}

/** One account's open page. */
public data class AccountPanelState(
    val username: String,
    val detail: AccountDetail? = null,
    val phase: SectionPhase = SectionPhase.Loading,
    val error: String? = null,
)

/** Everything the moderation panel shows. */
public data class ModerationUiState(
    val access: ModerationAccess = ModerationAccess.Checking,
    val section: ModerationSection = ModerationSection.Overview,
    val overview: OverviewState = OverviewState(),
    val reports: ReportsState = ReportsState(),
    val held: HeldState = HeldState(),
    val comments: CommentsState = CommentsState(),
    val standing: StandingState = StandingState(),
    val log: LogState = LogState(),
    val accounts: AccountsState = AccountsState(),
    /** The account page opened over the panel, or null. */
    val account: AccountPanelState? = null,
    /** What an action is working on now: a report, comment, user id or username. A control for one of them is held until it ends. */
    val busy: Set<String> = emptySet(),
    val message: UserMessage? = null,
)

/** What the creator can do in the panel. */
public sealed interface ModerationEvent {
    public data class Select(
        val section: ModerationSection,
    ) : ModerationEvent

    /** Reads the part in front again from its first page, and the open account. */
    public data object Refresh : ModerationEvent

    /** Reads the next page of the part in front and adds it to the list. */
    public data object LoadMore : ModerationEvent

    public data class SetReportStatus(
        val status: ReportStatus,
    ) : ModerationEvent

    public data class SetReportSort(
        val sort: ReportSort,
    ) : ModerationEvent

    public data class SetHeldSort(
        val sort: HeldSort,
    ) : ModerationEvent

    public data class SetCommentStatus(
        val status: CommentStatus,
    ) : ModerationEvent

    /** Searches the archive by the words in [query] and the author named by [username]; either may be empty. */
    public data class SearchComments(
        val query: String,
        val username: String,
    ) : ModerationEvent

    public data class SetLogAction(
        val action: LogAction?,
    ) : ModerationEvent

    /** Narrows the log to one account by [username], or to all of them when empty. */
    public data class SearchLog(
        val username: String,
    ) : ModerationEvent

    public data class SearchAccounts(
        val query: String,
    ) : ModerationEvent

    public data class SetAccountFilter(
        val filter: AccountFilter,
    ) : ModerationEvent

    public data class SetAccountSort(
        val sort: AccountSort,
    ) : ModerationEvent

    public data class OpenAccount(
        val username: String,
    ) : ModerationEvent

    public data object CloseAccount : ModerationEvent

    public data class ResolveReport(
        val reportId: String,
    ) : ModerationEvent

    public data class RemoveComment(
        val commentId: String,
        val reason: String,
        val clearReports: Boolean,
    ) : ModerationEvent

    public data class ReleaseComment(
        val commentId: String,
        val reason: String,
    ) : ModerationEvent

    public data class ClearReports(
        val commentId: String,
    ) : ModerationEvent

    public data class Mute(
        val userId: String,
        val length: MuteLength,
        val reason: String,
    ) : ModerationEvent

    public data class Unmute(
        val userId: String,
    ) : ModerationEvent

    public data class Ban(
        val userId: String,
        val reason: String,
    ) : ModerationEvent

    public data class Unban(
        val userId: String,
    ) : ModerationEvent

    /** The Standing form: mutes or bans the account named by [username]. */
    public data class ApplyStanding(
        val username: String,
        val ban: Boolean,
        val length: MuteLength,
        val reason: String,
    ) : ModerationEvent

    public data class SetVerified(
        val username: String,
        val verified: Boolean,
    ) : ModerationEvent

    public data class SetPrivate(
        val username: String,
        val isPrivate: Boolean,
    ) : ModerationEvent

    public data class SetCanAnimate(
        val username: String,
        val canAnimate: Boolean,
    ) : ModerationEvent

    public data class SetBio(
        val username: String,
        val bio: String,
    ) : ModerationEvent

    public data class RemoveAvatar(
        val username: String,
    ) : ModerationEvent

    public data class RemoveBanner(
        val username: String,
    ) : ModerationEvent

    public data class MessageShown(
        val id: Long,
    ) : ModerationEvent
}
