package moe.boundless.ui.app.community

import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.FriendRow
import moe.boundless.feature.social.home.CommunitySegment

/** The pure choices of the Community home and its friends list. */
internal object CommunityHomeRules {
    /** The guild-vs-guild board has its own segment, so the scope row offers the three reader boards only. */
    val ReaderScopes: List<BoardScope> = listOf(BoardScope.Global, BoardScope.Friends, BoardScope.Guild)

    /** The requests answered in place on the friends list. */
    const val INLINE_REQUESTS: Int = 3

    /** The scope a segment shows: the guild board belongs to the Guilds segment alone. */
    fun scopeFor(
        segment: CommunitySegment,
        current: BoardScope,
    ): BoardScope? =
        when {
            segment == CommunitySegment.Guilds -> BoardScope.Guilds
            segment == CommunitySegment.Boards && current == BoardScope.Guilds -> BoardScope.Global
            else -> null
        }

    /** Whether [entry] is the reader's own row on the board, which opens nothing. */
    fun isMine(
        me: BoardEntry?,
        entry: BoardEntry,
    ): Boolean =
        me != null && ((me.username != null && me.username == entry.username) || (me.position == entry.position && me.name == entry.name))

    /** Friends reading now come first, the rest after, each in list order. */
    fun split(items: List<FriendRow>): Pair<List<FriendRow>, List<FriendRow>> =
        items.filter { it.readingNow != null } to items.filter { it.readingNow == null }

    /** A username typed into the add box: trimmed and without a leading @. */
    fun username(typed: String): String = typed.trim().removePrefix("@")
}
