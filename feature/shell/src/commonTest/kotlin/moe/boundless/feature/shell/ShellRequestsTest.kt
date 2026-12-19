package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The `TabSwitchRequests` cases of the Flutter `nav_layout_shell_test` and `deep_link_handler_test`. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellRequestsTest {
    @Test
    fun `a request for a shown tab puts it in front and removes pushed screens`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.requests.request(AppTab.History)
            advanceUntilIdle()

            assertEquals(AppTab.History, shell.state.selected)
            assertEquals(ShellDestination.ShowTab(AppTab.History), shell.state.navRequest?.destination)
            assertNull(shell.requests.pending.value)
        }

    @Test
    fun `a request for a hidden tab lands on Library and is consumed`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.History, true)))
            shell.send(ShellEvent.SelectTab(AppTab.Browse))
            advanceUntilIdle()

            shell.requests.request(AppTab.History)
            advanceUntilIdle()

            assertEquals(AppTab.Library, shell.state.selected)
            assertEquals(ShellDestination.ShowTab(AppTab.Library), shell.state.navRequest?.destination)
            assertNull(shell.requests.pending.value)

            shell.requests.request(AppTab.Browse)
            advanceUntilIdle()
            assertEquals(AppTab.Browse, shell.state.selected)
        }

    @Test
    fun `a request for a visible tab follows the custom order`() =
        runShellTest {
            val order = listOf(AppTab.More, AppTab.Library, AppTab.History, AppTab.Browse, AppTab.Search)
            val shell = started(ShellFixture(NavLayout().withOrder(order)))

            shell.requests.request(AppTab.More)
            advanceUntilIdle()

            assertEquals(AppTab.More, shell.state.selected)
        }

    @Test
    fun `a request made before the shell exists is honored on the first frame`() =
        runShellTest {
            val requests = TabSwitchRequests()
            requests.request(AppTab.Search)

            val shell = started(ShellFixture(requests = requests))

            assertEquals(AppTab.Search, shell.state.selected)
            assertNull(requests.pending.value)
        }

    @Test
    fun `a cold request for a tab no longer in the bar lands on Library`() =
        runShellTest {
            val requests = TabSwitchRequests()
            requests.request(AppTab.Search)

            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.Search, true), requests = requests))

            assertEquals(AppTab.Library, shell.state.selected)
            assertEquals(ShellDestination.ShowTab(AppTab.Library), shell.state.navRequest?.destination)
            assertNull(requests.pending.value)
        }

    @Test
    fun `a request for the tab already in front still removes pushed screens`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.requests.request(AppTab.Library)
            advanceUntilIdle()

            assertEquals(ShellDestination.ShowTab(AppTab.Library), shell.state.navRequest?.destination)
        }

    @Test
    fun `a request is handled once and the handled event clears the navigation`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.requests.request(AppTab.Browse)
            advanceUntilIdle()
            val id = shell.state.navRequest!!.id

            shell.send(ShellEvent.NavHandled(id + 5))
            advanceUntilIdle()
            assertEquals(id, shell.state.navRequest?.id)

            shell.send(ShellEvent.NavHandled(id))
            advanceUntilIdle()
            assertNull(shell.state.navRequest)
        }

    @Test
    fun `leaving the shell stops it listening`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.leave()

            shell.requests.request(AppTab.Browse)
            advanceUntilIdle()

            assertEquals(AppTab.Browse, shell.requests.pending.value)
        }

    @Test
    fun `the mailbox takes a request once`() {
        val requests = TabSwitchRequests()
        requests.request(AppTab.Browse)

        assertEquals(AppTab.Browse, requests.consume())
        assertNull(requests.consume())
    }

    @Test
    fun `a newer request replaces one not yet taken`() {
        val requests = TabSwitchRequests()
        requests.request(AppTab.Browse)
        requests.request(AppTab.Search)

        assertEquals(AppTab.Search, requests.consume())
    }
}
