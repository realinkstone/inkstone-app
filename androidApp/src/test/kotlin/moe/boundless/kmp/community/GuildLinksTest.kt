package moe.boundless.kmp.community

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GuildLinksTest {
    @Test
    fun `the app scheme names a guild by its slug`() {
        assertEquals("kaze", GuildLinks.slug("boundless://guild/kaze"))
        assertEquals("ember-court", GuildLinks.slug("boundless://guild/Ember-Court/"))
    }

    @Test
    fun `the website path names a guild too`() {
        assertEquals("embr", GuildLinks.slug("https://boundless.moe/guild/EMBR"))
        assertEquals("embr", GuildLinks.slug("https://boundless.moe/guild/embr?utm=discord"))
    }

    @Test
    fun `a link that names no guild is left to the general parser`() {
        assertNull(GuildLinks.slug("boundless://library"))
        assertNull(GuildLinks.slug("https://boundless.moe/u/ren"))
        assertNull(GuildLinks.slug("https://example.com/guild/kaze"))
        assertNull(GuildLinks.slug("boundless://guild"))
        assertNull(GuildLinks.slug("boundless://guild/"))
        assertNull(GuildLinks.slug(""))
        assertNull(GuildLinks.slug(null))
    }

    @Test
    fun `a slug with odd characters is no guild`() {
        assertNull(GuildLinks.slug("boundless://guild/a%20b"))
        assertNull(GuildLinks.slug("boundless://guild/${"x".repeat(40)}"))
    }

    @Test
    fun `the mailbox holds one request until it is taken`() {
        GuildLinkRequests.offer("kaze")
        assertEquals("kaze", GuildLinkRequests.pending.value)

        GuildLinkRequests.offer("embr")
        GuildLinkRequests.consume("kaze")
        assertEquals("embr", GuildLinkRequests.pending.value)

        GuildLinkRequests.consume("embr")
        assertNull(GuildLinkRequests.pending.value)
    }
}
