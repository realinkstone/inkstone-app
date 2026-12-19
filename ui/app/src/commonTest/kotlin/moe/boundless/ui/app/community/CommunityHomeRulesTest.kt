package moe.boundless.ui.app.community

import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.FriendRow
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.ReadingNow
import moe.boundless.feature.social.home.CommunitySegment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommunityHomeRulesTest {
    private fun entry(
        position: Int,
        name: String,
        username: String? = null,
    ) = BoardEntry(position, name, username, null, null, null, 0, "0", null, null)

    private fun friend(
        name: String,
        reading: Boolean,
    ) = FriendRow(Person(name, name, null, null, null), if (reading) ReadingNow("T", null) else null, null, null)

    @Test
    fun `the guild board belongs to the guilds segment alone`() {
        assertEquals(BoardScope.Guilds, CommunityHomeRules.scopeFor(CommunitySegment.Guilds, BoardScope.Global))
        assertEquals(BoardScope.Global, CommunityHomeRules.scopeFor(CommunitySegment.Boards, BoardScope.Guilds))
        assertNull(CommunityHomeRules.scopeFor(CommunitySegment.Boards, BoardScope.Friends))
        assertNull(CommunityHomeRules.scopeFor(CommunitySegment.Friends, BoardScope.Guilds))
    }

    @Test
    fun `the reader scopes leave out the guild board`() {
        assertFalse(BoardScope.Guilds in CommunityHomeRules.ReaderScopes)
        assertEquals(3, CommunityHomeRules.ReaderScopes.size)
    }

    @Test
    fun `my row matches by username or by place and name`() {
        val me = entry(4, "Me", "me")
        assertTrue(CommunityHomeRules.isMine(me, entry(9, "Other name", "me")))
        assertTrue(CommunityHomeRules.isMine(me, entry(4, "Me", null)))
        assertFalse(CommunityHomeRules.isMine(me, entry(4, "Someone", "x")))
        assertFalse(CommunityHomeRules.isMine(null, entry(1, "A")))
    }

    @Test
    fun `friends reading now are split from the rest`() {
        val (reading, others) = CommunityHomeRules.split(listOf(friend("a", false), friend("b", true), friend("c", false)))
        assertEquals(listOf("b"), reading.map { it.person.username })
        assertEquals(listOf("a", "c"), others.map { it.person.username })
    }

    @Test
    fun `a typed username loses its at sign and spaces`() {
        assertEquals("kim", CommunityHomeRules.username("  @kim "))
        assertEquals("", CommunityHomeRules.username(" @ "))
    }

    @Test
    fun `a share of points shows one decimal under ten percent`() {
        assertEquals("4.5%", shareText(0.045))
        assertEquals("12%", shareText(0.123))
    }

    @Test
    fun `days left never go below zero`() {
        assertEquals(0, daysLeft(1_000L, 5_000L))
        assertEquals(2, daysLeft(2 * 86_400_000L + 5L, 0L))
        assertNull(daysLeft(null, 0L))
    }
}
