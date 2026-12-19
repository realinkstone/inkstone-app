package moe.boundless.kmp.navsettings

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigationSettingsRulesTest {
    @Test
    fun `the sidebar choice shows in a window whose shortest side is at least 600 dp`() {
        assertTrue(showsSidebarChoice(widthDp = 600f, heightDp = 900f))
        assertTrue(showsSidebarChoice(widthDp = 1200f, heightDp = 700f))
        assertTrue(showsSidebarChoice(widthDp = 840f, heightDp = 600f))
    }

    @Test
    fun `the sidebar choice stays away from a phone however it is held`() {
        assertFalse(showsSidebarChoice(widthDp = 599f, heightDp = 1200f))
        assertFalse(showsSidebarChoice(widthDp = 402f, heightDp = 874f))
        assertFalse(showsSidebarChoice(widthDp = 956f, heightDp = 440f))
    }
}
