package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** A double tap on the Library or Updates tab starts the update check that pull to refresh starts, through the holder. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellDoubleTapTest {
    // A bar holds five tabs, so Updates takes the place of History rather than joining the stock five.
    private val withUpdates = NavLayout().withReplaced(tab = AppTab.Updates, replaced = AppTab.History)

    private fun ShellFixture.checks(): List<UpdateTrigger> = updates.requests.map { it.trigger }

    @Test
    fun `one tap selects the tab and checks nothing`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.TabTapped(AppTab.Browse))
            advanceUntilIdle()

            assertEquals(AppTab.Browse, shell.state.selected)
            assertTrue(shell.checks().isEmpty())
        }

    @Test
    fun `two taps on Library start one manual check`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.TabTapped(AppTab.Library))
            shell.clock.advance(200.milliseconds)
            shell.send(ShellEvent.TabTapped(AppTab.Library))
            advanceUntilIdle()

            assertEquals(listOf(UpdateTrigger.Manual), shell.checks())
            assertEquals(AppTab.Library, shell.state.selected)
        }

    @Test
    fun `two taps on Updates start one manual check`() =
        runShellTest {
            val shell = started(ShellFixture(withUpdates))

            shell.send(ShellEvent.TabTapped(AppTab.Updates))
            shell.clock.advance(150.milliseconds)
            shell.send(ShellEvent.TabTapped(AppTab.Updates))
            advanceUntilIdle()

            assertEquals(listOf(UpdateTrigger.Manual), shell.checks())
            assertEquals(AppTab.Updates, shell.state.selected)
        }

    @Test
    fun `the first tap brings the tab to the front before the second arrives`() =
        runShellTest {
            val shell = started(ShellFixture(withUpdates))

            shell.send(ShellEvent.TabTapped(AppTab.Updates))

            assertEquals(AppTab.Updates, shell.state.selected)
            assertTrue(shell.checks().isEmpty())
        }

    @Test
    fun `two taps further apart than the window check nothing`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.TabTapped(AppTab.Library))
            shell.clock.advance(600.milliseconds)
            shell.send(ShellEvent.TabTapped(AppTab.Library))
            advanceUntilIdle()

            assertTrue(shell.checks().isEmpty())
        }

    @Test
    fun `two taps on Browse check nothing`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.TabTapped(AppTab.Browse))
            shell.clock.advance(100.milliseconds)
            shell.send(ShellEvent.TabTapped(AppTab.Browse))
            advanceUntilIdle()

            assertEquals(AppTab.Browse, shell.state.selected)
            assertTrue(shell.checks().isEmpty())
        }

    @Test
    fun `a tap on Library and then one on Updates check nothing`() =
        runShellTest {
            val shell = started(ShellFixture(withUpdates))

            shell.send(ShellEvent.TabTapped(AppTab.Library))
            shell.clock.advance(100.milliseconds)
            shell.send(ShellEvent.TabTapped(AppTab.Updates))
            advanceUntilIdle()

            assertTrue(shell.checks().isEmpty())
            assertEquals(AppTab.Updates, shell.state.selected)
        }

    @Test
    fun `three quick taps start one check and four start two`() =
        runShellTest {
            val shell = started(ShellFixture())

            repeat(3) {
                shell.send(ShellEvent.TabTapped(AppTab.Library))
                shell.clock.advance(100.milliseconds)
            }
            advanceUntilIdle()
            assertEquals(1, shell.checks().size)

            shell.send(ShellEvent.TabTapped(AppTab.Library))
            advanceUntilIdle()
            assertEquals(2, shell.checks().size)
        }

    @Test
    fun `two taps on a hidden tab select nothing and check nothing`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.TabTapped(AppTab.Updates))
            shell.clock.advance(100.milliseconds)
            shell.send(ShellEvent.TabTapped(AppTab.Updates))
            advanceUntilIdle()

            assertEquals(AppTab.Library, shell.state.selected)
            assertTrue(shell.checks().isEmpty())
        }

    @Test
    fun `the check runs until it ends and the shell asks once per double tap`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.updates.hold = true

            repeat(2) {
                shell.send(ShellEvent.TabTapped(AppTab.Library))
                shell.clock.advance(100.milliseconds)
            }
            advanceUntilIdle()

            // Joining a check that is already running is the runner's rule, so the shell only asks.
            assertEquals(listOf(UpdateTrigger.Manual), shell.checks())
            assertTrue(shell.updates.progress.value.running)

            shell.updates.gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(shell.updates.progress.value.running)
        }

    @Test
    fun `leaving the shell does not stop a check that began`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.updates.hold = true

            repeat(2) {
                shell.send(ShellEvent.TabTapped(AppTab.Library))
                shell.clock.advance(100.milliseconds)
            }
            advanceUntilIdle()
            shell.leave()
            shell.updates.gate.complete(Unit)
            advanceUntilIdle()

            assertFalse(shell.updates.progress.value.running)
        }
}
