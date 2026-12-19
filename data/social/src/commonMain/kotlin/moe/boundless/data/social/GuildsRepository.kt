package moe.boundless.data.social

import moe.boundless.core.model.community.Guild
import moe.boundless.core.model.community.GuildInviteOffer
import moe.boundless.core.model.community.GuildMember
import moe.boundless.core.model.community.GuildPage
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.core.model.community.GuildSettingsDraft
import moe.boundless.core.model.community.InviteExpiry
import moe.boundless.core.model.community.InviteLink
import moe.boundless.core.model.community.JoinMode
import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.RankDraft

/** Which join requests a queue lists. */
public enum class RequestStatus(
    public val key: String,
) {
    Pending("pending"),
    History("history"),
}

/** A page of a guild's members. */
public data class MemberPage(
    val items: List<GuildMember>,
    val more: Boolean,
)

/**
 * Guilds, over `/guilds`. Guilds are made in Discord; the app discovers, applies, manages and leaves. A write that works answers
 * with no body the app needs, so the screen loads the guild again. Refusals are [CommunityError]s.
 */
public interface GuildsRepository {
    /** Listed guilds, 20 a page from [offset]. */
    public suspend fun discover(
        query: String?,
        mode: JoinMode?,
        roleplayOnly: Boolean,
        language: String?,
        offset: Int,
    ): CommunityResult<GuildPage>

    /** The reader's own guild, or null when they have none. */
    public suspend fun mine(): CommunityResult<Guild?>

    public suspend fun guild(slug: String): CommunityResult<Guild>

    /** Joins an open guild. A full guild answers [CommunityError.Full] and the reader is on its waitlist. */
    public suspend fun join(slug: String): CommunityResult<Unit>

    public suspend fun apply(
        slug: String,
        answer: String?,
    ): CommunityResult<Unit>

    public suspend fun withdraw(slug: String): CommunityResult<Unit>

    /** Leaves and starts the 7 day cooldown. The leader must hand the guild on first ([CommunityError.Leader]). */
    public suspend fun leave(slug: String): CommunityResult<Unit>

    /** The invites waiting for the reader. */
    public suspend fun invites(): CommunityResult<List<GuildInviteOffer>>

    public suspend fun acceptInvite(token: String): CommunityResult<Unit>

    public suspend fun createInvite(
        slug: String,
        expires: InviteExpiry,
        uses: Int,
    ): CommunityResult<InviteLink>

    public suspend fun revokeInvites(slug: String): CommunityResult<Unit>

    public suspend fun requests(
        slug: String,
        status: RequestStatus,
    ): CommunityResult<List<GuildRequest>>

    public suspend fun approve(
        slug: String,
        requestId: String,
    ): CommunityResult<Unit>

    public suspend fun decline(
        slug: String,
        requestId: String,
        reason: String?,
    ): CommunityResult<Unit>

    public suspend fun banRequester(
        slug: String,
        requestId: String,
    ): CommunityResult<Unit>

    public suspend fun members(
        slug: String,
        query: String?,
        offset: Int,
    ): CommunityResult<MemberPage>

    public suspend fun setMemberRank(
        slug: String,
        username: String,
        rankId: String,
    ): CommunityResult<Unit>

    public suspend fun removeMember(
        slug: String,
        username: String,
    ): CommunityResult<Unit>

    public suspend fun banMember(
        slug: String,
        username: String,
    ): CommunityResult<Unit>

    public suspend fun ranks(slug: String): CommunityResult<List<Rank>>

    public suspend fun saveRanks(
        slug: String,
        ranks: List<RankDraft>,
    ): CommunityResult<List<Rank>>

    public suspend fun saveSettings(
        slug: String,
        settings: GuildSettingsDraft,
    ): CommunityResult<Unit>

    public suspend fun saveLook(
        slug: String,
        look: Look,
    ): CommunityResult<Unit>

    public suspend fun setGoal(
        slug: String,
        target: Int,
    ): CommunityResult<Unit>

    /** Hands the guild to a member. Leader only. */
    public suspend fun transfer(
        slug: String,
        username: String,
    ): CommunityResult<Unit>
}
