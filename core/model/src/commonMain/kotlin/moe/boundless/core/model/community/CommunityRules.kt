package moe.boundless.core.model.community

/** The rules of who may do what, so the three UIs hide and show the same buttons. The server checks every one again. */
public object CommunityRules {
    /** Whether the viewer holds [perm]. A leader holds all. */
    public fun can(
        viewer: ViewerState,
        perm: Perm,
    ): Boolean {
        val rank = viewer.rank ?: return false
        return viewer.member && (rank.isLeader || perm in rank.perms)
    }

    /** Whether [actor] outranks a member at [targetPosition]. Acting on an equal or higher rank is never allowed. */
    public fun outranks(
        actor: ViewerRank,
        targetPosition: Int,
    ): Boolean = actor.position < targetPosition

    /** Whether the viewer may use [perm] on a member at [targetPosition]: they hold it and outrank the member. */
    public fun canActOn(
        viewer: ViewerState,
        perm: Perm,
        targetPosition: Int,
    ): Boolean {
        val rank = viewer.rank ?: return false
        return can(viewer, perm) && outranks(rank, targetPosition)
    }

    /** The rights the viewer may hand to a rank: a rank cannot get a right its editor lacks. */
    public fun grantable(viewer: ViewerState): Set<Perm> {
        val rank = viewer.rank ?: return emptySet()
        return if (rank.isLeader) Perm.entries.toSet() else rank.perms
    }

    /** The ranks the viewer may give to a member: the ones strictly below their own. */
    public fun assignable(
        viewer: ViewerState,
        ranks: List<Rank>,
    ): List<Rank> {
        val rank = viewer.rank ?: return emptyList()
        return ranks.filter { outranks(rank, it.position) }
    }

    /** Whether the viewer may hand the guild to another member. Only the leader. */
    public fun canTransfer(viewer: ViewerState): Boolean = viewer.member && viewer.rank?.isLeader == true

    /** The faults in a rank list the editor can see before it asks: a blank name, a duplicate position, a right the editor lacks. */
    public fun rankIssues(
        viewer: ViewerState,
        drafts: List<RankDraft>,
    ): List<RankIssue> {
        val allowed = grantable(viewer)
        return buildList {
            drafts.forEachIndexed { index, draft ->
                if (draft.name.isBlank()) add(RankIssue.BlankName(index))
                if (!allowed.containsAll(draft.perms)) add(RankIssue.PermNotHeld(index, draft.perms - allowed))
                if (draft.color != null && !LookRules.isHex(draft.color)) add(RankIssue.BadColour(index))
            }
            val dup = drafts.groupBy { it.position }.filterValues { it.size > 1 }.keys
            if (dup.isNotEmpty()) add(RankIssue.DuplicatePosition(dup.toList()))
        }
    }
}

/** A fault in a rank list. [index] points into the list that was checked. */
public sealed interface RankIssue {
    public data class BlankName(
        val index: Int,
    ) : RankIssue

    public data class PermNotHeld(
        val index: Int,
        val perms: Set<Perm>,
    ) : RankIssue

    public data class BadColour(
        val index: Int,
    ) : RankIssue

    public data class DuplicatePosition(
        val positions: List<Int>,
    ) : RankIssue
}

/** Where the reader stands with a guild's door, in the order the page tells it. */
public sealed interface JoinStatus {
    public data object Member : JoinStatus

    public data object Banned : JoinStatus

    /** Left or removed lately; may come back at [untilMillis]. */
    public data class Cooldown(
        val untilMillis: Long,
    ) : JoinStatus

    public data object Pending : JoinStatus

    public data object Closed : JoinStatus

    public data object InviteOnly : JoinStatus

    public data class BarsNotMet(
        val checks: List<BarCheck>,
    ) : JoinStatus

    /** On the waitlist of a full open guild. */
    public data object Waitlisted : JoinStatus

    /** Joins at once, or goes on the waitlist when [waitlist] is true because the guild is full. */
    public data class CanJoin(
        val waitlist: Boolean,
    ) : JoinStatus

    public data object CanApply : JoinStatus

    /** The server says no and gives no reason the app can name. */
    public data object Unavailable : JoinStatus

    public companion object {
        /** The status of [guild] for the reader at [nowMillis]. */
        public fun of(
            guild: Guild,
            nowMillis: Long,
        ): JoinStatus {
            val viewer = guild.viewer
            val until = viewer.cooldownUntilMillis
            val failing = viewer.barChecks.filterNot { it.met }
            return when {
                viewer.member -> Member
                viewer.request == RequestState.Banned -> Banned
                until != null && until > nowMillis -> Cooldown(until)
                viewer.request == RequestState.Pending -> Pending
                viewer.waitlist -> Waitlisted
                guild.card.mode == JoinMode.Closed -> Closed
                guild.card.mode == JoinMode.Invite -> InviteOnly
                failing.isNotEmpty() -> BarsNotMet(failing)
                !viewer.canApply -> Unavailable
                guild.card.mode == JoinMode.Open -> CanJoin(guild.card.full)
                else -> CanApply
            }
        }
    }
}
