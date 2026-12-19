package moe.boundless.kmp.navigation

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The two notices of the tab scaffold: the exit question and the collapsed sidebar. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellNoticesTest {
    private val exit = "Press back again to exit"
    private val hidden = "Sidebar hidden"

    @Test
    fun `the exit question goes when the second press window ends`() =
        runTest {
            val host = SnackbarHostState()
            val job = backgroundScope.launch { showExitQuestion(host, exit) }
            runCurrent()
            assertEquals(exit, host.currentSnackbarData?.visuals?.message)

            advanceTimeBy(EXIT_NOTICE_MILLIS - 1)
            runCurrent()
            assertEquals(exit, host.currentSnackbarData?.visuals?.message)

            advanceTimeBy(1)
            runCurrent()
            assertNull(host.currentSnackbarData)
            assertTrue(job.isCompleted)
        }

    @Test
    fun `a notice that took the place of the exit question is not dismissed by its timer`() =
        runTest {
            val host = SnackbarHostState()
            backgroundScope.launch { showExitQuestion(host, exit) }
            runCurrent()

            backgroundScope.launch { showSidebarHidden(host, hidden, "Settings") }
            runCurrent()
            advanceTimeBy(EXIT_NOTICE_MILLIS + 1)
            runCurrent()

            assertEquals(hidden, host.currentSnackbarData?.visuals?.message)
        }

    @Test
    fun `the exit question replaces a sidebar notice that is still showing`() =
        runTest {
            val host = SnackbarHostState()
            backgroundScope.launch { showSidebarHidden(host, hidden, "Settings") }
            runCurrent()

            backgroundScope.launch { showExitQuestion(host, exit) }
            runCurrent()

            assertEquals(exit, host.currentSnackbarData?.visuals?.message)
        }

    @Test
    fun `dismissing by message leaves a different snackbar alone`() =
        runTest {
            val host = SnackbarHostState()
            backgroundScope.launch { host.showSnackbar(hidden, duration = SnackbarDuration.Indefinite) }
            runCurrent()

            host.dismissIfShowing(exit)
            runCurrent()
            assertEquals(hidden, host.currentSnackbarData?.visuals?.message)

            host.dismissIfShowing(hidden)
            runCurrent()
            assertNull(host.currentSnackbarData)
        }

    @Test
    fun `dismissing with nothing on screen does nothing`() {
        SnackbarHostState().dismissIfShowing(exit)
    }

    @Test
    fun `the sidebar notice reports the action when the reader takes it`() =
        runTest {
            val host = SnackbarHostState()
            var taken: Boolean? = null
            backgroundScope.launch { taken = showSidebarHidden(host, hidden, "Settings") }
            runCurrent()

            host.currentSnackbarData?.performAction()
            runCurrent()

            assertEquals(true, taken)
        }

    @Test
    fun `the sidebar notice reports no action when it goes by itself`() =
        runTest {
            val host = SnackbarHostState()
            var taken: Boolean? = null
            backgroundScope.launch { taken = showSidebarHidden(host, hidden, "Settings") }
            runCurrent()

            host.currentSnackbarData?.dismiss()
            runCurrent()

            assertEquals(false, taken)
        }

    @Test
    fun `the sidebar notice offers the action and stays as long as a default snackbar`() =
        runTest {
            val host = SnackbarHostState()
            backgroundScope.launch { showSidebarHidden(host, hidden, "Settings") }
            runCurrent()

            val visuals = host.currentSnackbarData?.visuals
            assertEquals("Settings", visuals?.actionLabel)
            assertEquals(SnackbarDuration.Short, visuals?.duration)
        }
}
