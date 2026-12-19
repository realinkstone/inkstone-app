package moe.boundless.core.model.community

/** One right a rank can hold. The leader's own rights are never listed. */
public enum class Perm(
    public val key: String,
) {
    Invite("invite"),
    ManageRequests("manage_requests"),
    Kick("kick"),
    Ban("ban"),
    ManageInfo("manage_info"),
    ManageRanks("manage_ranks"),
    ManageGoals("manage_goals"),
    ManageShelf("manage_shelf"),
    ViewAudit("view_audit"),
    ;

    public companion object {
        public fun of(key: String?): Perm? = entries.firstOrNull { it.key == key }
    }
}

/** The reader's own rank in a guild. */
public data class ViewerRank(
    val name: String,
    val position: Int,
    val perms: Set<Perm>,
) {
    /** The leader holds the first position and every right. */
    public val isLeader: Boolean get() = position == LEADER_POSITION

    public companion object {
        /** Position of the leader. Lower numbers outrank higher ones. */
        public const val LEADER_POSITION: Int = 0
    }
}

/** What the signed in reader may do with a guild, and what blocks them. */
public data class ViewerState(
    val member: Boolean,
    val rank: ViewerRank?,
    val request: RequestState,
    val cooldownUntilMillis: Long?,
    val canApply: Boolean,
    val barChecks: List<BarCheck>,
    val waitlist: Boolean,
)

/** A rank of a guild. [members] counts who holds it. */
public data class Rank(
    val id: String,
    val name: String,
    val position: Int,
    val color: String?,
    val perms: Set<Perm>,
    val members: Int,
)

/** A rank as the editor holds it. [id] is null for a rank that does not exist yet. */
public data class RankDraft(
    val id: String?,
    val name: String,
    val position: Int,
    val color: String?,
    val perms: Set<Perm>,
)

/** A member of a guild. [activeState] is the server's word for how recently they read. */
public data class GuildMember(
    val person: Person,
    val rankName: String,
    val position: Int,
    val activeState: String?,
)

/** A join request waiting for an officer. */
public data class GuildRequest(
    val id: String,
    val person: Person,
    val answer: String?,
    val level: Int,
    val chapters: Int,
    val streakDays: Int,
    val accountDays: Int,
    val atMillis: Long,
)

/** The settings a guild page edits. */
public data class GuildSettingsDraft(
    val mode: JoinMode,
    val question: String?,
    val bars: Bars,
    val roleplay: Boolean,
    val listed: Boolean,
    val language: String?,
    val description: String,
)
