package moe.boundless.desktop.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.desktop.ui.Themed
import kotlin.io.path.createTempFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class CommunitySidebarTest {
    @Test
    fun `the Community item is off until the reader turns it on and then opens the page`() =
        runComposeUiTest {
            var opened = 0
            var on by mutableStateOf(false)
            setContent {
                Themed { Sidebar(listOf(AppTab.Library, AppTab.More), AppTab.Library, community = on, onCommunity = { opened++ }) {} }
            }

            assertEquals(0, onAllNodesWithText("Community").fetchSemanticsNodes().size)
            on = true
            waitForIdle()
            onNodeWithText("Community").assertIsDisplayed()
            onNodeWithText("Community").performClick()
            assertEquals(1, opened)
        }

    @Test
    fun `with the Community tab listed there is one entry and it is the marked one over a Community page`() {
        val tabs = listOf(AppTab.Library, AppTab.Community, AppTab.More)
        assertFalse(DesktopTabs.showsCommunityItem(true, tabs))
        assertTrue(DesktopTabs.showsCommunityItem(true, listOf(AppTab.Library, AppTab.More)))
        assertFalse(DesktopTabs.showsCommunityItem(false, listOf(AppTab.Library)))
        assertEquals(AppTab.Community, DesktopTabs.markedOf(AppTab.Library, tabs, inCommunity = true))
        assertEquals(AppTab.Library, DesktopTabs.markedOf(AppTab.Library, tabs, inCommunity = false))
        assertEquals(AppTab.Library, DesktopTabs.markedOf(AppTab.Library, listOf(AppTab.Library), inCommunity = true))
    }

    @Test
    fun `a Friends link selects the Community tab when it is listed and pushes a page when it is not`() {
        assertTrue(DesktopTabs.friendsInTab(listOf(AppTab.Library, AppTab.Community)))
        assertFalse(DesktopTabs.friendsInTab(listOf(AppTab.Library, AppTab.More)))
    }

    @Test
    fun `the Community tab shows as a tab and is marked selected`() =
        runComposeUiTest {
            setContent {
                Themed { Sidebar(listOf(AppTab.Library, AppTab.Community), AppTab.Community, community = false) {} }
            }
            assertEquals(1, onAllNodesWithText("Community").fetchSemanticsNodes().size)
        }

    @Test
    fun `the store keeps the Community item with the rest and it starts off`() {
        val file = createTempFile("sidebar", ".properties")
        try {
            val store = SidebarStore.File(file)
            assertFalse(store.loadCommunity())
            store.saveCommunity(true)
            store.save(true)
            store.saveWidth(250f)
            assertTrue(SidebarChoice(store).community)
            assertEquals(true, store.load())
            assertEquals(250f, store.loadWidth())
            val choice = SidebarChoice(store)
            choice.showCommunity(false)
            assertFalse(SidebarStore.File(file).loadCommunity())
            assertFalse(SidebarStore.None.loadCommunity())
        } finally {
            file.toFile().delete()
        }
    }
}
