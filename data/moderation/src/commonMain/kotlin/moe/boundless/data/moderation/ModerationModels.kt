package moe.boundless.data.moderation

/** Who did something, or who it was done to: the small profile slice the moderation reads embed. */
public data class ModerationPerson(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String?,
)

/** The author of a comment as a moderator needs to see them: the person and where they stand. */
public data class CommentStanding(
    val person: ModerationPerson,
    /** The role key, such as `member` or `moderator`. */
    val role: String?,
    val verified: Boolean,
    val banned: Boolean,
    /** When an active mute ends, in epoch milliseconds, or null for none. */
    val mutedUntilMillis: Long?,
)

/** The title a comment belongs to. */
public data class ThreadSummary(
    val id: String,
    val title: String,
    val medium: String?,
)

/** A comment as the moderation queues show it. [body] is what was written, kept even for a removed comment so a moderator can judge it. */
public data class ModeratedComment(
    val id: String,
    val body: String?,
    /** `visible`, `held`, `removed` or `deleted`. */
    val status: String,
    val createdAtMillis: Long,
    val threadId: String?,
    val thread: ThreadSummary?,
    val score: Int,
    val rating: Int?,
    val gifUrl: String?,
    val isSpoiler: Boolean,
    val chapterLabel: String?,
    val openReportCount: Int,
    val author: CommentStanding?,
)

/** The comment a report on an account's page names. */
public data class ReportedComment(
    val id: String,
    val body: String?,
    val status: String,
    val author: ModerationPerson?,
)

/** One report on a comment. */
public data class ReportEntry(
    val id: String,
    val reason: String,
    val createdAtMillis: Long,
    /** When it was cleared, or null while it is open. */
    val resolvedAtMillis: Long?,
    val reportedBy: ModerationPerson?,
    /** The comment it names, on the reports an account's page lists; null inside a report group, which has the comment already. */
    val comment: ReportedComment? = null,
)

/** A reported comment with every report on it: the unit of the report queue, one card per comment. */
public data class ReportGroup(
    val comment: ModeratedComment?,
    val thread: ThreadSummary?,
    val reportCount: Int,
    val openCount: Int,
    val firstReportedMillis: Long?,
    val lastReportedMillis: Long?,
    val reports: List<ReportEntry>,
)

/** A held comment, caught by the profanity filter before anyone saw it. */
public data class HeldComment(
    val comment: ModeratedComment,
    val heldDays: Int,
)

/** One page of a moderation list. */
public data class ModerationPage<T>(
    val rows: List<T>,
    val total: Int,
    val page: Int,
    val pageCount: Int,
)

/** How many comments each status holds under the current search, for the archive's chips. */
public data class StatusCounts(
    val all: Int,
    val visible: Int,
    val held: Int,
    val removed: Int,
    val deleted: Int,
)

/** The comments archive: every status, searchable by words and by author. */
public data class CommentArchive(
    val page: ModerationPage<ModeratedComment>,
    val counts: StatusCounts?,
    /** The author the search was narrowed to, or null when none was asked for or none was found. */
    val author: ModerationPerson?,
)

/** An account that stands muted or banned, with why and by whom. */
public data class StandingEntry(
    val account: CommentStanding,
    val reason: String?,
    val moderator: ModerationPerson?,
    /** For a ban, when it began; for a mute, when it ends. */
    val sinceMillis: Long?,
    val untilMillis: Long?,
)

/** Who stands muted or banned from commenting now, and the mutes that lapsed and were never lifted. */
public data class Standing(
    val banned: List<StandingEntry>,
    val muted: List<StandingEntry>,
    val expired: List<StandingEntry>,
)

/** What a log row names as its subject: the comment, with the title it was on. */
public data class LogComment(
    val id: String,
    val body: String?,
    val status: String,
    val threadTitle: String?,
)

/** The report a log row cleared. */
public data class LogReport(
    val id: String,
    val reason: String,
    val threadTitle: String?,
)

/** One line of the moderation log, newest first. */
public data class LogEntry(
    val id: String,
    /** `remove_comment`, `release_comment`, `resolve_report`, `mute`, `unmute`, `ban` or `unban`. */
    val action: String,
    val label: String,
    val createdAtMillis: Long,
    val reason: String?,
    val moderator: ModerationPerson?,
    val target: ModerationPerson?,
    val comment: LogComment?,
    val report: LogReport?,
)

/** The moderation log with how many rows each action has under the current filter. */
public data class ModerationLog(
    val page: ModerationPage<LogEntry>,
    val counts: Map<String, Int>,
)

/** The panel's front page: what waits for a moderator and what the last thirty days did. */
public data class PanelOverview(
    val openReports: Int?,
    val openReportedComments: Int,
    val held: Int?,
    val banned: Int,
    val muted: Int,
    val removed: Int,
    val released: Int,
    val cleared: Int,
    val mutes: Int,
    val bans: Int,
    val lifted: Int,
)

/** One row of the accounts list. */
public data class AccountRow(
    val person: ModerationPerson,
    val role: String?,
    val verified: Boolean,
    val isPrivate: Boolean,
    val banned: Boolean,
    val mutedUntilMillis: Long?,
    val createdAtMillis: Long?,
)

/** A moderation event on an account, one of its last few. */
public data class StandingEvent(
    val id: String,
    val action: String,
    val label: String,
    val createdAtMillis: Long,
    val reason: String?,
    val moderator: ModerationPerson?,
)

/** An account's standing and what was done to it. */
public data class AccountStanding(
    val banned: Boolean,
    val mutedNow: Boolean,
    val mutedUntilMillis: Long?,
    val bannedSinceMillis: Long?,
    val banReason: String?,
    val lastActions: List<StandingEvent>,
    val removed: Int,
    val released: Int,
    val cleared: Int,
    val muted: Int,
    val bannedCount: Int,
)

/** How many reports an account filed or had filed about its comments, and the newest of them. */
public data class ReportSummary(
    val total: Int,
    val open: Int,
    val rows: List<ReportEntry>,
)

/** One account: who they are, where they stand and everything a moderator can do about them. */
public data class AccountDetail(
    val person: ModerationPerson,
    val bio: String,
    val role: String?,
    val roleLabel: String?,
    val verified: Boolean,
    val canAnimate: Boolean,
    val isPrivate: Boolean,
    val bannerUrl: String?,
    val createdAtMillis: Long?,
    val isSelf: Boolean,
    val email: String?,
    val emailConfirmed: Boolean?,
    val lastSignInMillis: Long?,
    val level: Int?,
    val standing: AccountStanding?,
    val reportsAbout: ReportSummary,
    val reportsBy: ReportSummary,
    val recentComments: List<ModeratedComment>,
    val commentCounts: StatusCounts?,
)

/** How long a mute lasts: the tokens the server takes. */
public enum class MuteLength(
    public val token: String,
) {
    OneHour("1h"),
    SixHours("6h"),
    OneDay("24h"),
    ThreeDays("3d"),
    OneWeek("7d"),
    ThirtyDays("30d"),

    /** Until a moderator lifts it. */
    UntilLifted("hold"),
}

/** The status filters of the report queue. */
public enum class ReportStatus(
    public val key: String,
) {
    Open("open"),
    Resolved("resolved"),
    All("all"),
}

/** The orderings of the report queue: the most recent report first, or the most reported comment first. */
public enum class ReportSort(
    public val key: String,
) {
    Recent("recent"),
    Volume("volume"),
}

/** The orderings of the held queue. */
public enum class HeldSort(
    public val key: String,
) {
    Oldest("oldest"),
    Newest("newest"),
}

/** The status filters of the comments archive. */
public enum class CommentStatus(
    public val key: String,
) {
    All("all"),
    Visible("visible"),
    Held("held"),
    Removed("removed"),
    Deleted("deleted"),
}

/** The filters of the accounts list. */
public enum class AccountFilter(
    public val key: String,
) {
    All("all"),
    Verified("verified"),
    Role("role"),
    Banned("banned"),
    Muted("muted"),
    Private("private"),
    Patreon("patreon"),
}

/** The orderings of the accounts list. */
public enum class AccountSort(
    public val key: String,
) {
    Newest("new"),
    Oldest("old"),
    Alphabetical("az"),
}

/** The actions the log can be narrowed to. A null action is all of them. */
public enum class LogAction(
    public val key: String,
) {
    RemoveComment("remove_comment"),
    ReleaseComment("release_comment"),
    ResolveReport("resolve_report"),
    Mute("mute"),
    Unmute("unmute"),
    Ban("ban"),
    Unban("unban"),
}
