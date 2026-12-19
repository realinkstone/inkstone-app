package moe.boundless.kmp.navigation

import kotlinx.serialization.Serializable

/*
 * The routes of Community, pushed over the tabs like the other pages. Argument routes are plain data: a guild is its slug, a reader
 * is the username with what the card needs to draw before anything is read, so a page survives process death.
 */

/** The Community home: boards, friends and guilds. */
@Serializable
internal data object CommunityDest

/** The friend requests and nudges waiting for the reader. */
@Serializable
internal data object FriendRequestsDest

/** What friends may see and who may reach the reader, and the block list. */
@Serializable
internal data object FriendPrivacyDest

/** Shared With You: the titles friends sent, and the ones the reader sent. */
@Serializable
internal data object ShareInboxDest

/** Another reader: their card and the friend buttons. [friend] is true when the list the reader came from knows them as a friend. */
@Serializable
internal data class ReaderProfileDest(
    val username: String,
    val name: String = "",
    val portrait: String? = null,
    val accent: String? = null,
    val friend: Boolean = false,
    val frame: String? = null,
    val c0: String? = null,
    val c1: String? = null,
)

/** Discover: the public guilds. */
@Serializable
internal data object DiscoverDest

/** A guild page. A null [slug] is the reader's own guild. */
@Serializable
internal data class GuildDest(
    val slug: String? = null,
)

@Serializable
internal data class GuildMembersDest(
    val slug: String,
)

@Serializable
internal data class GuildRequestsDest(
    val slug: String,
)

@Serializable
internal data class GuildRanksDest(
    val slug: String,
)

@Serializable
internal data class GuildSettingsDest(
    val slug: String,
)

@Serializable
internal data class GuildLookDest(
    val slug: String,
)
