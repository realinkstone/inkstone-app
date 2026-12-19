package moe.boundless.kmp.navigation

import android.content.Intent
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.feature.shell.AppLinkRequests
import moe.boundless.feature.shell.TabSwitchRequests
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaunchIntentsTest {
    private val links = AppLinkRequests()
    private val tabs = TabSwitchRequests()

    private fun deliver(
        dataString: String?,
        tabName: String?,
        recreated: Boolean,
    ) = LaunchIntents.deliver(LaunchIntents.read(dataString, tabName, recreated), links, tabs)

    @Test
    fun `a link on a fresh start becomes an offer`() {
        deliver("boundless://library", tabName = null, recreated = false)

        assertEquals(listOf("boundless://library"), links.pending.value)
        assertNull(tabs.pending.value)
    }

    @Test
    fun `a link on a new intent becomes an offer`() {
        // A new intent never asks "recreated": the activity is running and was woken.
        deliver("boundless://series?ext=a&manga=b", tabName = null, recreated = false)

        assertEquals(listOf("boundless://series?ext=a&manga=b"), links.pending.value)
    }

    @Test
    fun `a link is not replayed when the activity was recreated`() {
        deliver("boundless://library", tabName = null, recreated = true)

        assertTrue(links.pending.value.isEmpty())
        assertNull(LaunchIntents.read("boundless://library", null, recreated = true))
    }

    @Test
    fun `a shortcut tab becomes a tab request`() {
        deliver(dataString = null, tabName = "history", recreated = false)

        assertEquals(AppTab.History, tabs.pending.value)
        assertTrue(links.pending.value.isEmpty())
    }

    @Test
    fun `More is read by its stored name`() {
        deliver(dataString = null, tabName = "settings", recreated = false)

        assertEquals(AppTab.More, tabs.pending.value)
    }

    @Test
    fun `a shortcut tab is not replayed when the activity was recreated`() {
        deliver(dataString = null, tabName = "history", recreated = true)

        assertNull(tabs.pending.value)
    }

    @Test
    fun `an empty intent offers nothing`() {
        assertNull(LaunchIntents.read(dataString = null, tabName = null, recreated = false))
        deliver(dataString = null, tabName = null, recreated = false)

        assertTrue(links.pending.value.isEmpty())
        assertNull(tabs.pending.value)
    }

    @Test
    fun `a blank link and a name this build does not know offer nothing`() {
        assertNull(LaunchIntents.read(dataString = "   ", tabName = "downloads", recreated = false))
        assertNull(LaunchIntents.read(dataString = "", tabName = "", recreated = false))
    }

    @Test
    fun `an intent with both a link and a tab offers both`() {
        val offer = LaunchIntents.read("boundless://browse", "browse", recreated = false)

        assertNotNull(offer)
        assertEquals("boundless://browse", offer.link)
        assertEquals(AppTab.Browse, offer.tab)
    }

    @Test
    fun `two links in a row wait in order`() {
        deliver("boundless://library", tabName = null, recreated = false)
        deliver("boundless://history", tabName = null, recreated = false)

        assertEquals(listOf("boundless://library", "boundless://history"), links.pending.value)
    }

    @Test
    fun `the shortcut extra is the name the shortcuts publish`() {
        assertEquals("moe.boundless.kmp.TAB", LaunchIntents.EXTRA_TAB)
    }

    @Test
    fun `a plain start is not a replay`() {
        assertFalse(LaunchIntents.isReplay(hasSavedState = false, flags = 0))
        assertFalse(LaunchIntents.isReplay(hasSavedState = false, flags = Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Test
    fun `saved state makes a replay`() {
        assertTrue(LaunchIntents.isReplay(hasSavedState = true, flags = 0))
    }

    @Test
    fun `a relaunch from Recents makes a replay`() {
        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY

        assertTrue(LaunchIntents.isReplay(hasSavedState = false, flags = flags))
    }
}
