package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarMode
import moe.boundless.core.model.navigation.SidebarPreference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tab bar, sidebar and selection cases of the Flutter `nav_layout_shell_test`, `root_shell_sidebar_test` and `root_shell_test`. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellLayoutTest {
    @Test
    fun `before the layout is read the shell shows the stock tabs with Library in front`() =
        runShellTest {
            val shell = ShellFixture()

            assertFalse(shell.state.isLoaded)
            assertEquals(allTabs, shell.state.tabs)
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `once read the shell shows the stock five tabs`() =
        runShellTest {
            val shell = started(ShellFixture())

            assertTrue(shell.state.isLoaded)
            assertEquals(allTabs, shell.state.tabs)
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `a custom order is the order of the bar and Library is still where the app lands`() =
        runShellTest {
            val order = listOf(AppTab.History, AppTab.Library, AppTab.More, AppTab.Browse, AppTab.Search)
            val shell = started(ShellFixture(NavLayout().withOrder(order)))

            assertEquals(order, shell.state.tabs)
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `a hidden tab is absent from the tabs`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.Search, true).withHidden(AppTab.History, true)))

            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.More), shell.state.tabs)
        }

    @Test
    fun `choosing a tab puts it in front`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()

            assertEquals(AppTab.Browse, shell.state.selected)
        }

    @Test
    fun `choosing a tab that is hidden does nothing`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.History, true)))

            shell.send(ShellEvent.SelectTab(AppTab.History))
            advanceUntilIdle()

            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `choosing the tab in front leaves it in front and asks for no navigation`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()

            assertEquals(AppTab.Browse, shell.state.selected)
            assertNull(shell.state.navRequest)
        }

    @Test
    fun `the selected tab survives a reorder`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()

            shell.layout.update { it.withOrder(listOf(AppTab.More, AppTab.History, AppTab.Browse, AppTab.Library, AppTab.Search)) }
            advanceUntilIdle()

            assertEquals(AppTab.Browse, shell.state.selected)
            assertEquals(2, shell.state.tabs.indexOf(AppTab.Browse))
        }

    @Test
    fun `hiding the tab in front falls back to Library and showing it again does not move the reader`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.send(ShellEvent.SelectTab(AppTab.History))
            advanceUntilIdle()

            shell.layout.update { it.withHidden(AppTab.History, true) }
            advanceUntilIdle()
            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.More), shell.state.tabs)
            assertEquals(AppTab.Library, shell.state.selected)

            shell.layout.update { it.withHidden(AppTab.History, false) }
            advanceUntilIdle()
            assertTrue(AppTab.History in shell.state.tabs)
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `a phone shows the bar and nothing else`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.resize(402.0, 874.0)
            advanceUntilIdle()

            assertEquals(SidebarMode.None, shell.state.chrome.sidebar)
            assertTrue(shell.state.chrome.showsTabBar)
            assertFalse(shell.state.chrome.canSummonSidebar)
        }

    @Test
    fun `a wide tablet docks the sidebar and drops the bar`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.resize(1194.0, 834.0)
            advanceUntilIdle()

            assertEquals(SidebarMode.Docked, shell.state.chrome.sidebar)
            assertFalse(shell.state.chrome.showsTabBar)
        }

    @Test
    fun `a narrower tablet keeps the bar and can summon the sidebar`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.resize(834.0, 1194.0)
            advanceUntilIdle()

            assertEquals(SidebarMode.Drawer, shell.state.chrome.sidebar)
            assertTrue(shell.state.chrome.showsTabBar)
            assertTrue(shell.state.chrome.canSummonSidebar)
        }

    @Test
    fun `the preference decides when the sidebar docks and a change reaches the shell at once`() =
        runShellTest {
            val shell = started(ShellFixture(sidebar = SidebarPreference.Hidden))
            shell.resize(1376.0, 1032.0)
            advanceUntilIdle()
            assertEquals(SidebarMode.Drawer, shell.state.chrome.sidebar)

            shell.sidebar.setPreference(SidebarPreference.Auto)
            advanceUntilIdle()
            assertEquals(SidebarMode.Docked, shell.state.chrome.sidebar)
            assertEquals(SidebarPreference.Auto, shell.state.sidebarPreference)
        }

    @Test
    fun `a resize from wide to narrow swaps the sidebar for the bar`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.resize(1194.0, 834.0)
            advanceUntilIdle()
            assertEquals(SidebarMode.Docked, shell.state.chrome.sidebar)

            shell.resize(678.0, 834.0)
            advanceUntilIdle()
            assertEquals(SidebarMode.None, shell.state.chrome.sidebar)
            assertTrue(shell.state.chrome.showsTabBar)
        }

    @Test
    fun `a Mac window always docks the sidebar even before it is measured`() =
        runShellTest {
            val shell = started(ShellFixture(isMac = true))

            assertEquals(SidebarMode.Docked, shell.state.chrome.sidebar)
            shell.resize(480.0, 400.0)
            advanceUntilIdle()
            assertEquals(SidebarMode.Docked, shell.state.chrome.sidebar)
        }

    @Test
    fun `hide on scroll follows the switch and reduced motion`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(hideBarOnScroll = true)))
            shell.resize(402.0, 874.0)
            advanceUntilIdle()
            assertTrue(shell.state.chrome.barHidesOnScroll)

            shell.send(ShellEvent.ReduceMotionChanged(true))
            advanceUntilIdle()
            assertFalse(shell.state.chrome.barHidesOnScroll)

            shell.send(ShellEvent.ReduceMotionChanged(false))
            shell.layout.update { it.copy(hideBarOnScroll = false) }
            advanceUntilIdle()
            assertFalse(shell.state.chrome.barHidesOnScroll)
        }

    @Test
    fun `the Continue button belongs to the Library tab and follows the switch`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(continueButton = true)))
            shell.resize(402.0, 874.0)
            advanceUntilIdle()
            assertTrue(shell.state.chrome.showsContinueButton)

            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()
            assertFalse(shell.state.chrome.showsContinueButton)

            shell.send(ShellEvent.SelectTab(AppTab.Library))
            advanceUntilIdle()
            assertTrue(shell.state.chrome.showsContinueButton)
        }

    @Test
    fun `collapsing the sidebar stores hidden and raises the notice and pinning stores shown`() =
        runShellTest {
            val shell = started(ShellFixture(sidebar = SidebarPreference.Shown))

            shell.send(ShellEvent.CollapseSidebar)
            advanceUntilIdle()
            assertEquals(SidebarPreference.Hidden, shell.sidebar.current)
            assertEquals(ShellNoticeKind.SidebarHidden, shell.state.notice?.kind)

            shell.send(ShellEvent.PinSidebar)
            advanceUntilIdle()
            assertEquals(SidebarPreference.Shown, shell.sidebar.current)
        }

    @Test
    fun `summoning the sidebar once is remembered`() =
        runShellTest {
            val shell = started(ShellFixture())
            assertFalse(shell.state.sidebarSummonLearned)

            shell.send(ShellEvent.SidebarSummoned)
            advanceUntilIdle()

            assertTrue(shell.state.sidebarSummonLearned)
        }

    @Test
    fun `a notice is cleared by its own id only`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.send(ShellEvent.CollapseSidebar)
            advanceUntilIdle()
            val id = shell.state.notice!!.id

            shell.send(ShellEvent.NoticeShown(id + 1))
            advanceUntilIdle()
            assertEquals(id, shell.state.notice?.id)

            shell.send(ShellEvent.NoticeShown(id))
            advanceUntilIdle()
            assertNull(shell.state.notice)
        }

    @Test
    fun `a bar holds five tabs however many the layout shows`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(hidden = emptySet())))

            assertEquals(listOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History, AppTab.More), shell.state.tabs)
        }

    @Test
    fun `a docked sidebar shows every tab the layout shows`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(hidden = emptySet())))

            shell.resize(1194.0, 834.0)
            advanceUntilIdle()

            assertEquals(AppTab.Default, shell.state.tabs)
        }

    @Test
    fun `a Mac shows every tab the layout shows`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(hidden = emptySet()), isMac = true))

            assertEquals(AppTab.Default, shell.state.tabs)
        }

    @Test
    fun `the tab in front falls back to Library when a narrower window's bar leaves it out`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(hidden = emptySet())))
            shell.resize(1194.0, 834.0)
            advanceUntilIdle()
            shell.send(ShellEvent.SelectTab(AppTab.Stats))
            advanceUntilIdle()
            assertEquals(AppTab.Stats, shell.state.selected)

            shell.resize(678.0, 834.0)
            advanceUntilIdle()

            assertEquals(AppTab.Library, shell.state.selected)
            assertEquals(5, shell.state.tabs.size)
        }
}
