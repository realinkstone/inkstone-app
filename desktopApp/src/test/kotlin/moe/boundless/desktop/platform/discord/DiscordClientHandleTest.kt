package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.core.model.presence.DiscordAppScreen
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The client's hold on a pipe handle on every path that is not the quiet one, against an in-memory pipe: a handle is closed when the
 * handshake throws, when the client's scope ends and when closing it fails. No Windows pipe is needed.
 */
class DiscordClientHandleTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val library = DiscordActivities.screen(DiscordAppScreen.Library)

    @AfterTest
    fun stop() {
        scope.cancel()
    }

    private fun client(
        pipes: List<ScriptedPipe>,
        within: CoroutineScope = scope,
    ) = DiscordIpcClient(
        connector = ScriptedPipes(pipes),
        scope = within,
        pipeNames = listOf("test-pipe"),
        processId = PID,
        timing = DiscordTiming(stepMillis = STEP_MILLIS, pollMillis = POLL_MILLIS, retryMillis = RETRY_MILLIS, stepPollMillis = 2),
    )

    private fun await(condition: () -> Boolean): Boolean {
        val deadline = System.nanoTime() + AWAIT_NANOS
        while (System.nanoTime() < deadline) {
            if (condition()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return condition()
    }

    @Test
    fun `a handshake that throws leaves no handle open`() {
        val pipe = ScriptedPipe(throwOnWrite = true)
        val client = client(listOf(pipe))

        runBlocking { client.setActivity(library) }

        assertTrue(await { pipe.closeCount >= 1 }, "the handle is closed")
        Thread.sleep(SETTLE_MILLIS)
        assertEquals(1, pipe.closeCount, "and closed once")
    }

    @Test
    fun `the end of the client's scope closes the connection`() {
        val pipe = ScriptedPipe()
        val own = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val client = client(listOf(pipe), own)
        runBlocking { client.setActivity(library) }
        assertTrue(await { pipe.activities.size == 1 }, "the card arrived")

        own.cancel()

        assertTrue(await { pipe.closeCount == 1 }, "the handle did not outlive the worker")
    }

    @Test
    fun `a handle that will not close is dropped and the next pipe is used`() {
        val broken = ScriptedPipe(failWritesAfterHandshake = true, failClose = true)
        val good = ScriptedPipe()
        val client = client(listOf(broken, good))

        runBlocking { client.setActivity(library) }

        assertTrue(await { good.activities.size == 1 }, "the card goes to a fresh connection")
        assertEquals(1, broken.closeCount)
        // The worker is still alive after the close that failed.
        runBlocking { client.clearActivity() }
        assertTrue(await { good.activities.size == 2 })
    }

    private companion object {
        const val PID = 4242L
        const val STEP_MILLIS = 500L
        const val POLL_MILLIS = 20L
        const val RETRY_MILLIS = 100L
        const val SETTLE_MILLIS = 300L
        const val AWAIT_NANOS = 10_000_000_000L
    }
}
