package moe.boundless.core.model.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The window sizes and cases of the Flutter `root_shell_sidebar_test`, `root_shell_behavior_test` and `nav_layout_shell_test`. */
class SidebarLayoutTest {
    private val iPad11Portrait = 834.0 to 1194.0
    private val iPad11Landscape = 1194.0 to 834.0
    private val iPad13Portrait = 1032.0 to 1376.0
    private val iPad13Landscape = 1376.0 to 1032.0
    private val iPadMiniPortrait = 744.0 to 1133.0
    private val phone = 402.0 to 874.0
    private val phoneMaxLandscape = 956.0 to 440.0
    private val halfSplitView = 678.0 to 1024.0
    private val androidHalfSplit = 640.0 to 900.0

    private fun mode(
        preference: SidebarPreference,
        size: Pair<Double, Double>,
        isMac: Boolean = false,
    ) = SidebarLayout.mode(preference, isMac, size.first, size.second)

    @Test
    fun `auto docks the sidebar from 1000 wide`() {
        assertEquals(SidebarMode.Docked, mode(SidebarPreference.Auto, iPad11Landscape))
        assertEquals(SidebarMode.Docked, mode(SidebarPreference.Auto, iPad13Portrait))
        assertEquals(SidebarMode.Docked, mode(SidebarPreference.Auto, iPad13Landscape))
    }

    @Test
    fun `auto leaves a narrower tablet with the bar and a summonable sidebar`() {
        assertEquals(SidebarMode.Drawer, mode(SidebarPreference.Auto, iPad11Portrait))
        assertEquals(SidebarMode.Drawer, mode(SidebarPreference.Auto, iPadMiniPortrait))
    }

    @Test
    fun `just under and exactly at the dock width`() {
        assertEquals(SidebarMode.Drawer, SidebarLayout.mode(SidebarPreference.Auto, false, 999.5, 800.0))
        assertEquals(SidebarMode.Docked, SidebarLayout.mode(SidebarPreference.Auto, false, 1000.0, 800.0))
    }

    @Test
    fun `shown docks the sidebar wherever the window has room for it`() {
        assertEquals(SidebarMode.Docked, mode(SidebarPreference.Shown, iPadMiniPortrait))
        assertEquals(SidebarMode.Docked, mode(SidebarPreference.Shown, iPad11Portrait))
    }

    @Test
    fun `hidden never docks it but a tablet can still summon it`() {
        assertEquals(SidebarMode.Drawer, mode(SidebarPreference.Hidden, iPad13Landscape))
        assertEquals(SidebarMode.Drawer, mode(SidebarPreference.Hidden, iPad11Portrait))
    }

    @Test
    fun `a phone has neither a docked sidebar nor a drawer in any orientation`() {
        for (preference in SidebarPreference.entries) {
            assertEquals(SidebarMode.None, mode(preference, phone))
            assertEquals(SidebarMode.None, mode(preference, phoneMaxLandscape))
        }
    }

    @Test
    fun `a narrow tablet window has neither`() {
        for (preference in SidebarPreference.entries) {
            assertEquals(SidebarMode.None, mode(preference, halfSplitView))
            assertEquals(SidebarMode.None, mode(preference, androidHalfSplit))
        }
    }

    @Test
    fun `the window needs a 600 shortest side and a 700 width`() {
        assertTrue(SidebarLayout.fits(700.0, 600.0))
        assertFalse(SidebarLayout.fits(699.0, 800.0))
        assertFalse(SidebarLayout.fits(900.0, 599.0))
        assertFalse(SidebarLayout.fits(956.0, 440.0))
    }

    @Test
    fun `a Mac window docks the sidebar at any size and for any preference`() {
        for (preference in SidebarPreference.entries) {
            assertEquals(SidebarMode.Docked, mode(preference, 480.0 to 400.0, isMac = true))
            assertEquals(SidebarMode.Docked, mode(preference, 1280.0 to 800.0, isMac = true))
        }
    }

    @Test
    fun `an unknown stored preference reads as auto`() {
        assertEquals(SidebarPreference.Auto, SidebarPreference.ofStoredName("sideways"))
        assertEquals(SidebarPreference.Auto, SidebarPreference.ofStoredName(null))
        assertEquals(SidebarPreference.Hidden, SidebarPreference.ofStoredName("hidden"))
        assertEquals(SidebarPreference.Shown, SidebarPreference.ofStoredName("shown"))
    }

    private fun chrome(
        size: Pair<Double, Double>,
        layout: NavLayout = NavLayout(),
        selected: AppTab = AppTab.Library,
        isMac: Boolean = false,
        reduceMotion: Boolean = false,
        preference: SidebarPreference = SidebarPreference.Auto,
    ) = ShellChrome.of(layout, preference, isMac, size.first, size.second, selected, reduceMotion)

    @Test
    fun `a phone shows the bar and nothing summons a sidebar`() {
        val chrome = chrome(phone)

        assertTrue(chrome.showsTabBar)
        assertFalse(chrome.canSummonSidebar)
        assertEquals(SidebarMode.None, chrome.sidebar)
    }

    @Test
    fun `a tablet with a summonable sidebar keeps the bar`() {
        val chrome = chrome(iPad11Portrait)

        assertTrue(chrome.showsTabBar)
        assertTrue(chrome.canSummonSidebar)
    }

    @Test
    fun `the docked sidebar has no bar to hide`() {
        val chrome = chrome(iPad11Landscape, NavLayout(hideBarOnScroll = true))

        assertFalse(chrome.showsTabBar)
        assertFalse(chrome.barHidesOnScroll)
        assertFalse(chrome.canSummonSidebar)
    }

    @Test
    fun `hide on scroll needs the switch and a bar and yields to reduced motion`() {
        assertFalse(chrome(phone).barHidesOnScroll)
        assertTrue(chrome(phone, NavLayout(hideBarOnScroll = true)).barHidesOnScroll)
        assertFalse(chrome(phone, NavLayout(hideBarOnScroll = true), reduceMotion = true).barHidesOnScroll)
        assertTrue(chrome(iPad11Portrait, NavLayout(hideBarOnScroll = true)).barHidesOnScroll)
    }

    @Test
    fun `the Continue button is off by default and shows on the Library only`() {
        val on = NavLayout(continueButton = true)

        assertFalse(chrome(phone).showsContinueButton)
        assertTrue(chrome(phone, on).showsContinueButton)
        assertFalse(chrome(phone, on, selected = AppTab.Browse).showsContinueButton)
        assertFalse(chrome(phone, on, selected = AppTab.More).showsContinueButton)
    }

    @Test
    fun `the Continue button never shows beside a docked sidebar`() {
        assertFalse(chrome(iPad11Landscape, NavLayout(continueButton = true)).showsContinueButton)
        assertTrue(chrome(iPad11Portrait, NavLayout(continueButton = true)).showsContinueButton)
    }

    @Test
    fun `the Mac shell has no bar no button and no hide on scroll`() {
        val chrome = chrome(1280.0 to 800.0, NavLayout(continueButton = true, hideBarOnScroll = true), isMac = true)

        assertEquals(SidebarMode.Docked, chrome.sidebar)
        assertFalse(chrome.showsTabBar)
        assertFalse(chrome.showsContinueButton)
        assertFalse(chrome.barHidesOnScroll)
    }
}
