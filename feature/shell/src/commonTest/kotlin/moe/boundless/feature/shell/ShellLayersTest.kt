package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A phone bar keeps its five tabs; with layers on, the shown tabs past them are double tap partners. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellLayersTest {
    private val everyTab = NavLayout(hidden = emptySet())

    @Test
    fun `with layers the tabs the bar has no room for become layers`() =
        runShellTest {
            val shell = started(ShellFixture(everyTab, layers = true))

            assertEquals(5, shell.state.tabs.size)
            assertTrue(AppTab.Library in shell.state.tabs && AppTab.More in shell.state.tabs)
            assertEquals(listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community), shell.state.layers)
        }

    @Test
    fun `every layer is the partner of a bar tab`() =
        runShellTest {
            val shell = started(ShellFixture(everyTab, layers = true))

            assertEquals(
                shell.state.layers.toSet(),
                shell.state.pairs.values
                    .toSet(),
            )
            assertTrue(
                shell.state.pairs.keys
                    .all { it in shell.state.tabs },
            )
        }

    @Test
    fun `a chosen pair reaches the state`() =
        runShellTest {
            val shell = started(ShellFixture(everyTab.withPairChosen(AppTab.More, AppTab.Stats), layers = true))

            assertEquals(AppTab.Stats, shell.state.pairs[AppTab.More])
        }

    @Test
    fun `without layers there are no pairs`() =
        runShellTest {
            assertEquals(emptyMap(), started(ShellFixture(everyTab)).state.pairs)
        }

    @Test
    fun `a docked sidebar has no pairs`() =
        runShellTest {
            assertEquals(emptyMap(), started(ShellFixture(everyTab, isMac = true, layers = true)).state.pairs)
        }

    @Test
    fun `without layers the bar leaves them out as before`() =
        runShellTest {
            val shell = started(ShellFixture(everyTab))

            assertEquals(5, shell.state.tabs.size)
            assertEquals(emptyList(), shell.state.layers)
        }

    @Test
    fun `a layer can be selected and stays in front`() =
        runShellTest {
            val shell = started(ShellFixture(everyTab, layers = true))

            shell.send(ShellEvent.SelectTab(AppTab.Stats))

            assertEquals(AppTab.Stats, shell.state.selected)
        }

    @Test
    fun `a stock layout has no layers`() =
        runShellTest {
            val shell = started(ShellFixture(layers = true))

            assertEquals(emptyList(), shell.state.layers)
        }

    @Test
    fun `a docked sidebar shows every tab and no layers`() =
        runShellTest {
            val shell = started(ShellFixture(everyTab, isMac = true, layers = true))

            assertEquals(9, shell.state.tabs.size)
            assertEquals(emptyList(), shell.state.layers)
        }
}
