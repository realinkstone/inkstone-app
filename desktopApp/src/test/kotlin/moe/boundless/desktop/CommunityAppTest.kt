package moe.boundless.desktop

import moe.boundless.desktop.ui.community.FriendsLinks
import moe.boundless.desktop.ui.community.GuildLinks
import kotlin.test.Test
import kotlin.test.assertTrue

/** The links Community takes before the general link router sees them. */
class CommunityAppTest {
    @Test
    fun `a guild link is taken and other links are left alone`() {
        assertTrue(GuildLinks.offer("boundless://guild/kaze-readers"))
        assertTrue(!GuildLinks.offer("boundless://downloads"))
    }

    @Test
    fun `the friends link is taken and other links are left alone`() {
        assertTrue(FriendsLinks.offer("boundless://friends"))
        FriendsLinks.taken()
        assertTrue(!FriendsLinks.offer("boundless://downloads"))
    }
}
