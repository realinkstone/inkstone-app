package moe.boundless.kmp.navigation

import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.ShellChrome
import moe.boundless.core.model.navigation.SidebarPreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Each cell of the table in design 12.3, as the chrome rule answers it and as the suite scaffold draws it. */
class SuiteMappingTest {
    private fun chrome(
        preference: SidebarPreference,
        width: Double,
        height: Double,
        isMac: Boolean = false,
    ): ShellChrome = ShellChrome.of(NavLayout(), preference, isMac, width, height, AppTab.Library)

    private fun typeAt(
        preference: SidebarPreference,
        width: Double,
        height: Double,
    ): NavigationSuiteType = suiteTypeFor(chrome(preference, width, height))

    @Test
    fun `a phone upright or turned gets the bar whatever the choice`() {
        for (preference in SidebarPreference.entries) {
            assertEquals(NavigationSuiteType.NavigationBar, typeAt(preference, 402.0, 874.0), "upright, $preference")
            assertEquals(NavigationSuiteType.NavigationBar, typeAt(preference, 956.0, 440.0), "turned, $preference")
        }
    }

    @Test
    fun `a phone cannot slide the sidebar over`() {
        for (preference in SidebarPreference.entries) {
            assertFalse(chrome(preference, 402.0, 874.0).canSummonSidebar, "$preference")
        }
    }

    @Test
    fun `a narrow tablet window gets the bar whatever the choice`() {
        for (preference in SidebarPreference.entries) {
            assertEquals(NavigationSuiteType.NavigationBar, typeAt(preference, 678.0, 1024.0), "$preference")
            assertEquals(NavigationSuiteType.NavigationBar, typeAt(preference, 640.0, 900.0), "$preference")
            assertFalse(chrome(preference, 640.0, 900.0).canSummonSidebar, "$preference")
        }
    }

    @Test
    fun `a tablet upright gets the bar and a drawer under Automatic and Never`() {
        for (preference in listOf(SidebarPreference.Auto, SidebarPreference.Hidden)) {
            val upright = chrome(preference, 834.0, 1194.0)

            assertEquals(NavigationSuiteType.NavigationBar, suiteTypeFor(upright), "$preference")
            assertTrue(upright.canSummonSidebar, "$preference")
        }
    }

    @Test
    fun `the cinematic style folds a docked sidebar to the rail and leaves the bar alone`() {
        val docked = chrome(SidebarPreference.Shown, 834.0, 1194.0)
        val phone = chrome(SidebarPreference.Auto, 390.0, 844.0)

        assertEquals(NavigationSuiteType.NavigationRail, suiteTypeFor(docked, cinematic = true))
        assertEquals(NavigationSuiteType.NavigationDrawer, suiteTypeFor(docked, cinematic = false))
        assertEquals(NavigationSuiteType.NavigationBar, suiteTypeFor(phone, cinematic = true))
    }

    @Test
    fun `a tablet upright docks the sidebar under Always`() {
        val upright = chrome(SidebarPreference.Shown, 834.0, 1194.0)

        assertEquals(NavigationSuiteType.NavigationDrawer, suiteTypeFor(upright))
        assertFalse(upright.canSummonSidebar)
    }

    @Test
    fun `a wide tablet window docks the sidebar under Automatic and Always`() {
        for (preference in listOf(SidebarPreference.Auto, SidebarPreference.Shown)) {
            assertEquals(NavigationSuiteType.NavigationDrawer, typeAt(preference, 1194.0, 834.0), "$preference turned")
            assertEquals(NavigationSuiteType.NavigationDrawer, typeAt(preference, 1032.0, 1376.0), "$preference 13 inch upright")
            assertEquals(NavigationSuiteType.NavigationDrawer, typeAt(preference, 1376.0, 1032.0), "$preference 13 inch turned")
        }
    }

    @Test
    fun `a wide tablet window keeps the bar and a drawer under Never`() {
        for ((width, height) in listOf(1194.0 to 834.0, 1032.0 to 1376.0, 1376.0 to 1032.0)) {
            val window = chrome(SidebarPreference.Hidden, width, height)

            assertEquals(NavigationSuiteType.NavigationBar, suiteTypeFor(window), "$width by $height")
            assertTrue(window.canSummonSidebar, "$width by $height")
        }
    }

    @Test
    fun `an Android foldable crosses from the bar to the docked sidebar when it opens`() {
        val folded = chrome(SidebarPreference.Auto, 360.0, 800.0)
        val unfolded = chrome(SidebarPreference.Auto, 1100.0, 900.0)

        assertEquals(NavigationSuiteType.NavigationBar, suiteTypeFor(folded))
        assertEquals(NavigationSuiteType.NavigationDrawer, suiteTypeFor(unfolded))
    }

    @Test
    fun `a Mac window always docks the sidebar`() {
        for (preference in SidebarPreference.entries) {
            val mac = chrome(preference, 800.0, 600.0, isMac = true)

            assertEquals(NavigationSuiteType.NavigationDrawer, suiteTypeFor(mac), "$preference")
        }
    }

    @Test
    fun `the rail is never chosen`() {
        val windows = listOf(402.0 to 874.0, 678.0 to 1024.0, 834.0 to 1194.0, 1194.0 to 834.0, 1376.0 to 1032.0)
        for (preference in SidebarPreference.entries) {
            for ((width, height) in windows) {
                val type = typeAt(preference, width, height)
                assertTrue(
                    type == NavigationSuiteType.NavigationBar || type == NavigationSuiteType.NavigationDrawer,
                    "$preference at $width by $height",
                )
            }
        }
    }

    @Test
    fun `the unmeasured window is the bar`() {
        assertEquals(NavigationSuiteType.NavigationBar, suiteTypeFor(ShellChrome.Compact))
    }
}
