package moe.boundless.core.model.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PushTest {
    @Test
    fun theTableSpellsPlatformsInLowercase() {
        assertEquals(listOf("android", "ios", "macos"), DevicePlatform.entries.map { it.storedName })
    }

    @Test
    fun onlyTheAppsOwnLinksAreFollowed() {
        assertEquals("boundless://series?ext=a&manga=1", PushLinks.safe("boundless://series?ext=a&manga=1"))
        assertEquals("https://boundless.moe/u/ann", PushLinks.safe(" https://boundless.moe/u/ann "))
        assertEquals("BOUNDLESS://library", PushLinks.safe("BOUNDLESS://library"))
        assertNull(PushLinks.safe("https://evil.example/boundless.moe/"))
        assertNull(PushLinks.safe("https://boundless.moe.evil.example/"))
        assertNull(PushLinks.safe("javascript:alert(1)"))
        assertNull(PushLinks.safe("  "))
        assertNull(PushLinks.safe(null))
    }

    @Test
    fun aMessageKeepsItsWordsAndAnApprovedLinkOnly() {
        val message = PushLinks.message("New reply", "Ann replied", mapOf("link" to "boundless://history"))
        assertEquals(PushMessage("New reply", "Ann replied", "boundless://history"), message)

        val bare = PushLinks.message(" ", null, mapOf("link" to "ftp://x"))
        assertEquals(PushMessage(null, null, null), bare)
    }
}
