package moe.boundless.kmp.ui.components

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.UserMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MessageHostTest {
    @Test
    fun `a message is on screen until it goes and is then acknowledged once`() =
        runTest {
            val host = SnackbarHostState()
            val shown = mutableListOf<Long>()
            val job = launch { showMessageOnce(UserMessage(id = 7, text = "Installed Foo"), host) { shown += it } }
            runCurrent()

            assertEquals("Installed Foo", host.currentSnackbarData?.visuals?.message)
            assertTrue(shown.isEmpty(), "acknowledged while still on screen")

            host.currentSnackbarData?.dismiss()
            runCurrent()

            assertEquals(listOf(7L), shown)
            assertTrue(job.isCompleted)
            assertNull(host.currentSnackbarData)
        }

    @Test
    fun `a message cut short by the screen leaving is not acknowledged`() =
        runTest {
            val host = SnackbarHostState()
            val shown = mutableListOf<Long>()
            val job = launch { showMessageOnce(UserMessage(id = 3, text = "Updated Foo"), host) { shown += it } }
            runCurrent()

            job.cancel()
            runCurrent()

            assertTrue(shown.isEmpty(), "acknowledged after cancellation")
            assertNull(host.currentSnackbarData)
        }

    @Test
    fun `an error stays longer and can be dismissed`() {
        val visuals = MessageVisuals(UserMessage(id = 1, text = "Could not install Foo.", isError = true))
        assertTrue(visuals.isError)
        assertTrue(visuals.withDismissAction)
        assertEquals(SnackbarDuration.Long, visuals.duration)
    }

    @Test
    fun `a notice goes by itself`() {
        val visuals = MessageVisuals(UserMessage(id = 2, text = "Installed Foo"))
        assertFalse(visuals.isError)
        assertFalse(visuals.withDismissAction)
        assertEquals(SnackbarDuration.Short, visuals.duration)
        assertNull(visuals.actionLabel)
    }
}
