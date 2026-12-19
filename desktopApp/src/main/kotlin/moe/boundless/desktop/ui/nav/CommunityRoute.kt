package moe.boundless.desktop.ui.nav

import moe.boundless.ui.app.community.ReaderProfileTarget

/** The Community pages. They have no route in the Android table, so they sit apart from [Route] like [MoreRoute]. */
internal sealed interface CommunityRoute : Route {
    /** Boards, friends and guilds. */
    data object Home : CommunityRoute

    data object Requests : CommunityRoute

    data object Privacy : CommunityRoute

    data object Discover : CommunityRoute

    /** The titles friends sent the reader, and the ones the reader sent. */
    data object Shares : CommunityRoute

    /** Another reader's page: [target] is what the card draws before anything is read, and whether the opener knows them as a friend. */
    data class Reader(
        val target: ReaderProfileTarget,
    ) : CommunityRoute

    /** A guild's page; [slug] null is the reader's own guild. */
    data class Guild(
        val slug: String?,
    ) : CommunityRoute

    data class GuildRequests(
        val slug: String,
    ) : CommunityRoute

    data class GuildRanks(
        val slug: String,
    ) : CommunityRoute

    data class GuildSettings(
        val slug: String,
    ) : CommunityRoute

    data class GuildLook(
        val slug: String,
    ) : CommunityRoute

    data class GuildMembers(
        val slug: String,
    ) : CommunityRoute
}
