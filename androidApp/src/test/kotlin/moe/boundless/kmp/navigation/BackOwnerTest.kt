package moe.boundless.kmp.navigation

import moe.boundless.core.model.navigation.RootBackAction
import moe.boundless.core.model.navigation.RootBackPolicy
import moe.boundless.core.model.navigation.RootBackState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The two Dart cases of the back guard, root_shell_drawer_test and root_shell_behavior_test, as the order of the two handlers. */
class BackOwnerTest {
    @Test
    fun `the scaffold handler is on while the sidebar is open`() {
        assertTrue(scaffoldEnabled(sidebarOpen = true, confirmExit = false))
    }

    @Test
    fun `the scaffold handler is on while Confirm Before Exiting is on`() {
        assertTrue(scaffoldEnabled(sidebarOpen = false, confirmExit = true))
    }

    @Test
    fun `the scaffold handler is off with neither`() {
        assertFalse(scaffoldEnabled(sidebarOpen = false, confirmExit = false))
    }

    @Test
    fun `back with the drawer open keeps a Library selection`() {
        // Sidebar open and a title selected: the scaffold closes only the sidebar while the Library's handler is off.
        assertEquals(BackOwner.Scaffold, BackOwner.of(sidebarOpen = true, confirmExit = false, selectedCount = 1))
        assertEquals(BackOwner.Scaffold, BackOwner.of(sidebarOpen = true, confirmExit = true, selectedCount = 1))
        val policy = RootBackPolicy()
        assertEquals(RootBackAction.CloseSidebar, policy.onBack(RootBackState(sidebarOpen = true, confirmExit = true), 0L))

        // The next press belongs to the Library's handler, which clears the selection.
        assertEquals(BackOwner.Library, BackOwner.of(sidebarOpen = false, confirmExit = true, selectedCount = 1))
    }

    @Test
    fun `with Confirm Before Exiting on back while selecting titles only clears the selection`() {
        assertEquals(BackOwner.Library, BackOwner.of(sidebarOpen = false, confirmExit = true, selectedCount = 3))
        // The scaffold was never asked, so nothing is armed: the press after the selection is gone is the first question.
        val policy = RootBackPolicy()
        assertEquals(RootBackAction.AskToConfirm, policy.onBack(RootBackState(confirmExit = true), 0L))
    }

    @Test
    fun `with the switch off the Library still owns the press while titles are selected`() {
        // The case the scaffold's disabled handler would lose: without the Library's own, the system would leave the app.
        assertFalse(scaffoldEnabled(sidebarOpen = false, confirmExit = false))
        assertEquals(BackOwner.Library, BackOwner.of(sidebarOpen = false, confirmExit = false, selectedCount = 1))
    }

    @Test
    fun `with nothing selected and the switch on the scaffold asks and a second press inside two seconds exits`() {
        assertEquals(BackOwner.Scaffold, BackOwner.of(sidebarOpen = false, confirmExit = true, selectedCount = 0))
        val policy = RootBackPolicy()
        val state = RootBackState(confirmExit = true)

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(state, 0L))
        assertEquals(RootBackAction.Exit, policy.onBack(state, 1_500L))
    }

    @Test
    fun `a second press after two seconds asks again`() {
        val policy = RootBackPolicy()
        val state = RootBackState(confirmExit = true)

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(state, 0L))
        assertEquals(RootBackAction.AskToConfirm, policy.onBack(state, 2_100L))
    }

    @Test
    fun `with nothing selected and the switch off the system leaves the app`() {
        assertEquals(BackOwner.System, BackOwner.of(sidebarOpen = false, confirmExit = false, selectedCount = 0))
    }

    @Test
    fun `the sidebar goes before the selection and the selection before the question`() {
        val order =
            listOf(
                BackOwner.of(sidebarOpen = true, confirmExit = true, selectedCount = 2),
                BackOwner.of(sidebarOpen = false, confirmExit = true, selectedCount = 2),
                BackOwner.of(sidebarOpen = false, confirmExit = true, selectedCount = 0),
            )

        assertEquals(listOf(BackOwner.Scaffold, BackOwner.Library, BackOwner.Scaffold), order)
    }
}
