package moe.boundless.core.model.community

/** How a guild takes members. */
public enum class JoinMode(
    public val key: String,
) {
    Open("open"),
    Request("request"),
    Invite("invite"),
    Closed("closed"),
    ;

    /** Whether the mode may be listed in Discover: invite only and closed guilds are private. */
    public val canBeListed: Boolean get() = this == Open || this == Request

    public companion object {
        /** The mode a server word names, or closed when the word is unknown so nobody is invited by mistake. */
        public fun of(key: String?): JoinMode = entries.firstOrNull { it.key == key } ?: Closed
    }
}

/** A season medal. */
public enum class Medal(
    public val key: String,
) {
    Gold("gold"),
    Silver("silver"),
    Bronze("bronze"),
    ;

    public companion object {
        public fun of(key: String?): Medal? = entries.firstOrNull { it.key == key }
    }
}

/** The signed in reader's standing with a guild's join requests. */
public enum class RequestState(
    public val key: String,
) {
    None("none"),
    Pending("pending"),
    Declined("declined"),
    Banned("banned"),
    ;

    public companion object {
        public fun of(key: String?): RequestState = entries.firstOrNull { it.key == key } ?: None
    }
}

/** A bar a guild asks of a newcomer. */
public enum class BarKind(
    public val key: String,
) {
    AccountDays("accountDays"),
    Chapters("chapters"),
    StreakDays("streakDays"),
    ;

    public companion object {
        public fun of(key: String?): BarKind? = entries.firstOrNull { it.key == key }
    }
}

/** The bars a guild sets. A null bar is not asked. */
public data class Bars(
    val accountDays: Int?,
    val chapters: Int?,
    val streakDays: Int?,
) {
    /** Whether any bar is set. */
    public val any: Boolean get() = accountDays != null || chapters != null || streakDays != null
}

/** How the reader stands against one bar. [have] is theirs, [need] the guild's. Only the reader's own numbers are ever sent. */
public data class BarCheck(
    val kind: BarKind,
    val need: Int,
    val have: Int,
    val met: Boolean,
)

/** One guild in a list or a board. */
public data class GuildCard(
    val slug: String,
    val name: String,
    val tag: String,
    val look: Look,
    val mode: JoinMode,
    val listed: Boolean,
    val roleplay: Boolean,
    val language: String?,
    val members: Int,
    val active: Int,
    val full: Boolean,
    val seasonRank: Int?,
    val medal: Medal?,
)

/** The goal a guild sets for the week. */
public data class WeeklyGoal(
    val target: Int,
    val done: Int,
)

/** A person in the guild's front line, with the name of their rank. */
public data class GuildLeader(
    val person: Person,
    val rankName: String,
)

/** A guild page. Every number is the server's. */
public data class Guild(
    val card: GuildCard,
    val description: String,
    val question: String?,
    val bars: Bars,
    val founderLevel: Int,
    val weeklyGoal: WeeklyGoal?,
    val leadership: List<GuildLeader>,
    val viewer: ViewerState,
)

/** One page of guilds. */
public data class GuildPage(
    val items: List<GuildCard>,
    val total: Int,
    val more: Boolean,
)

/** A person's invite to a guild. */
public data class GuildInviteOffer(
    val token: String,
    val guild: GuildCard?,
)

/** How long an invite link lives. */
public enum class InviteExpiry(
    public val key: String,
) {
    Day("1d"),
    Week("7d"),
    Never("never"),
}

/** A fresh invite link as the server made it. [token] goes into the link the app builds. */
public data class InviteLink(
    val token: String,
    val url: String?,
)
