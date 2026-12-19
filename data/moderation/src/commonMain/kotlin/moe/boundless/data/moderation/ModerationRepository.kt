package moe.boundless.data.moderation

import moe.boundless.core.common.Outcome

/**
 * The creator's moderation panel: the reads of the website's creator panel and every action it has. Each call carries the creator's
 * access token, which the caller gets per call and never holds. A failure has a message safe to show; a refusal such as muting your
 * own account carries the server's own words. An action answers with the sentence to show, such as "Comment removed.".
 */
public interface ModerationRepository {
    /** What waits for a moderator and what the last thirty days did. */
    public suspend fun overview(accessToken: String): Outcome<PanelOverview>

    /** The report queue, one group for each reported comment. */
    public suspend fun reports(
        accessToken: String,
        status: ReportStatus = ReportStatus.Open,
        sort: ReportSort = ReportSort.Recent,
        page: Int = 1,
    ): Outcome<ModerationPage<ReportGroup>>

    /** The comments the profanity filter held back, oldest first unless [sort] says otherwise. */
    public suspend fun held(
        accessToken: String,
        sort: HeldSort = HeldSort.Oldest,
        page: Int = 1,
    ): Outcome<ModerationPage<HeldComment>>

    /** The archive of every comment, narrowed by [status], the words in [query] and the author named by [username]. */
    public suspend fun comments(
        accessToken: String,
        status: CommentStatus = CommentStatus.All,
        query: String = "",
        username: String = "",
        page: Int = 1,
    ): Outcome<CommentArchive>

    /** Who stands muted or banned from commenting. */
    public suspend fun standing(accessToken: String): Outcome<Standing>

    /** The moderation log, narrowed to one [action] and one account by [username] when given. */
    public suspend fun log(
        accessToken: String,
        action: LogAction? = null,
        username: String = "",
        page: Int = 1,
    ): Outcome<ModerationLog>

    /** The accounts of the site. */
    public suspend fun accounts(
        accessToken: String,
        query: String = "",
        filter: AccountFilter = AccountFilter.All,
        sort: AccountSort = AccountSort.Newest,
        page: Int = 1,
    ): Outcome<ModerationPage<AccountRow>>

    /** One account's page. */
    public suspend fun account(
        accessToken: String,
        username: String,
    ): Outcome<AccountDetail>

    /** Clears one report with no action on its comment. */
    public suspend fun resolveReport(
        accessToken: String,
        reportId: String,
    ): Outcome<String>

    /** Removes a comment for every reader. With [clearReports] every open report on it is cleared in the same step. */
    public suspend fun removeComment(
        accessToken: String,
        commentId: String,
        reason: String?,
        clearReports: Boolean,
    ): Outcome<String>

    /** Makes a held comment public. */
    public suspend fun releaseComment(
        accessToken: String,
        commentId: String,
        reason: String?,
    ): Outcome<String>

    /** Clears every open report on a comment with no action on the comment. */
    public suspend fun clearReports(
        accessToken: String,
        commentId: String,
    ): Outcome<String>

    /** Mutes an account from commenting for [length]. A mute already running is extended. */
    public suspend fun mute(
        accessToken: String,
        userId: String,
        length: MuteLength,
        reason: String?,
    ): Outcome<String>

    public suspend fun unmute(
        accessToken: String,
        userId: String,
    ): Outcome<String>

    /** Bans an account from commenting until a moderator lifts it. Sign in, sync and reading are untouched. */
    public suspend fun ban(
        accessToken: String,
        userId: String,
        reason: String?,
    ): Outcome<String>

    public suspend fun unban(
        accessToken: String,
        userId: String,
    ): Outcome<String>

    /** The Standing form: mutes ([length]) or bans ([ban]) the account named by [username]. */
    public suspend fun applyStanding(
        accessToken: String,
        username: String,
        ban: Boolean,
        length: MuteLength,
        reason: String?,
    ): Outcome<String>

    public suspend fun setVerified(
        accessToken: String,
        username: String,
        verified: Boolean,
    ): Outcome<String>

    public suspend fun setPrivate(
        accessToken: String,
        username: String,
        isPrivate: Boolean,
    ): Outcome<String>

    public suspend fun setCanAnimate(
        accessToken: String,
        username: String,
        canAnimate: Boolean,
    ): Outcome<String>

    /** Replaces the bio, or clears it when [bio] is empty. */
    public suspend fun setBio(
        accessToken: String,
        username: String,
        bio: String,
    ): Outcome<String>

    public suspend fun removeAvatar(
        accessToken: String,
        username: String,
    ): Outcome<String>

    public suspend fun removeBanner(
        accessToken: String,
        username: String,
    ): Outcome<String>
}
