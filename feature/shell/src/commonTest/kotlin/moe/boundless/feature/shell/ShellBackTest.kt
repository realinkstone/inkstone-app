package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds

/** The `confirm before exiting` and sidebar cases of the Flutter `root_shell_behavior_test`, through the holder. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellBackTest {
    private fun ShellFixture.destination(): ShellDestination? = state.navRequest?.destination

    @Test
    fun `with confirm off back leaves the app at once`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()

            assertEquals(ShellDestination.ExitApp, shell.destination())
            assertNull(shell.state.notice)
        }

    @Test
    fun `with confirm on the first back asks and a second within two seconds exits`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(confirmExit = true)))

            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()
            assertEquals(ShellNoticeKind.PressBackAgainToExit, shell.state.notice?.kind)
            assertNull(shell.destination())

            shell.clock.advance(1500.milliseconds)
            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()
            assertEquals(ShellDestination.ExitApp, shell.destination())
        }

    @Test
    fun `a second back after two seconds asks again`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(confirmExit = true)))

            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()
            val first = shell.state.notice!!.id

            shell.clock.advance(2100.milliseconds)
            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()

            assertNull(shell.destination())
            assertEquals(ShellNoticeKind.PressBackAgainToExit, shell.state.notice?.kind)
            assertEquals(first + 1, shell.state.notice?.id)
        }

    @Test
    fun `back closes the summoned sidebar first and does not start the question`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout(confirmExit = true)))

            shell.send(ShellEvent.BackPressed(sidebarOpen = true))
            advanceUntilIdle()
            assertEquals(ShellDestination.CloseSidebar, shell.destination())
            assertNull(shell.state.notice)

            shell.send(ShellEvent.NavHandled(shell.state.navRequest!!.id))
            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()
            assertEquals(ShellNoticeKind.PressBackAgainToExit, shell.state.notice?.kind)
        }

    @Test
    fun `turning the switch on later is taken into account`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.layout.update { it.copy(confirmExit = true) }
            advanceUntilIdle()

            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()

            assertEquals(ShellNoticeKind.PressBackAgainToExit, shell.state.notice?.kind)
        }

    @Test
    fun `back leaves from any tab the same way`() =
        runShellTest {
            val shell = started(ShellFixture())
            shell.send(ShellEvent.SelectTab(AppTab.Browse))

            shell.send(ShellEvent.BackPressed(sidebarOpen = false))
            advanceUntilIdle()

            assertEquals(ShellDestination.ExitApp, shell.destination())
        }
}
