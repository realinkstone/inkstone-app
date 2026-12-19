package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.AppTab
import moe.boundless.kmp.ui.TestTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class NavigationTagsTest {
    @Test
    fun `the shell tags are the names tests use`() {
        assertEquals("nav_host", NavigationTags.HOST)
        assertEquals("nav_continue_button", NavigationTags.CONTINUE_BUTTON)
        assertEquals("nav_sidebar_pin", NavigationTags.SIDEBAR_PIN)
        assertEquals("nav_sidebar_collapse", NavigationTags.SIDEBAR_COLLAPSE)
        assertEquals("nav_sidebar_drawer", NavigationTags.SIDEBAR_DRAWER)
        assertEquals("nav_sidebar_hint", NavigationTags.SIDEBAR_HINT)
        assertEquals("nav_notices", NavigationTags.NOTICES)
    }

    @Test
    fun `a sidebar row is tagged by its tab`() {
        assertEquals("nav_drawer_library", NavigationTags.drawerRow(AppTab.Library))
        assertEquals("nav_drawer_settings", NavigationTags.drawerRow(AppTab.More))
    }

    @Test
    fun `every shell tag is different from every other and from the tab tags`() {
        val tags =
            listOf(
                NavigationTags.HOST,
                NavigationTags.CONTINUE_BUTTON,
                NavigationTags.SIDEBAR_PIN,
                NavigationTags.SIDEBAR_COLLAPSE,
                NavigationTags.SIDEBAR_DRAWER,
                NavigationTags.SIDEBAR_HINT,
                NavigationTags.NOTICES,
            ) + AppTab.entries.map { NavigationTags.drawerRow(it) } + AppTab.entries.map { it.testTag }

        assertEquals(tags.size, tags.toSet().size)
    }

    @Test
    fun `the Continue Reading button is not the series page button the benchmarks tap`() {
        assertNotEquals(TestTags.CONTINUE_BUTTON, NavigationTags.CONTINUE_BUTTON)
    }
}
