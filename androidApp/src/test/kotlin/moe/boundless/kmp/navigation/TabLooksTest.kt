package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.AppTab
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.TestTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class TabLooksTest {
    @Test
    fun `each tab says its own word`() {
        assertEquals(R.string.nav_library, AppTab.Library.labelRes())
        assertEquals(R.string.nav_browse, AppTab.Browse.labelRes())
        assertEquals(R.string.nav_search, AppTab.Search.labelRes())
        assertEquals(R.string.nav_history, AppTab.History.labelRes())
        assertEquals(R.string.nav_more, AppTab.More.labelRes())
    }

    @Test
    fun `no two tabs share a word`() {
        assertEquals(
            AppTab.entries.size,
            AppTab.entries
                .map { it.labelRes() }
                .toSet()
                .size,
        )
    }

    @Test
    fun `a shown tab draws a different icon than one that is not`() {
        for (tab in AppTab.entries) {
            assertNotEquals(tab.icon(selected = true), tab.icon(selected = false), "the $tab icon does not change when selected")
        }
    }

    @Test
    fun `the five tabs draw five different icons`() {
        assertEquals(
            AppTab.entries.size,
            AppTab.entries
                .map { it.icon(selected = false) }
                .toSet()
                .size,
        )
        assertEquals(
            AppTab.entries.size,
            AppTab.entries
                .map { it.icon(selected = true) }
                .toSet()
                .size,
        )
    }

    @Test
    fun `the tabs carry the tags the benchmarks tap`() {
        assertEquals(TestTags.TAB_LIBRARY, AppTab.Library.testTag)
        assertEquals(TestTags.TAB_BROWSE, AppTab.Browse.testTag)
        assertEquals(TestTags.TAB_SEARCH, AppTab.Search.testTag)
        assertEquals(TestTags.TAB_HISTORY, AppTab.History.testTag)
        assertEquals(TestTags.TAB_SETTINGS, AppTab.More.testTag)
    }

    @Test
    fun `the tag names are the ones the benchmarks use`() {
        assertEquals("tab_library", AppTab.Library.testTag)
        assertEquals("tab_browse", AppTab.Browse.testTag)
        assertEquals("tab_search", AppTab.Search.testTag)
        assertEquals("tab_history", AppTab.History.testTag)
        assertEquals("tab_settings", AppTab.More.testTag)
    }

    @Test
    fun `no two tabs share a tag`() {
        assertEquals(
            AppTab.entries.size,
            AppTab.entries
                .map { it.testTag }
                .toSet()
                .size,
        )
    }

    @Test
    fun `no tab tag is also a tag of the shell`() {
        val shell = listOf(NavigationTags.HOST, NavigationTags.CONTINUE_BUTTON, NavigationTags.SIDEBAR_PIN, NavigationTags.NOTICES)
        assertTrue(AppTab.entries.none { it.testTag in shell })
    }
}
