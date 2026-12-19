package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.core.model.presence.DiscordAppScreen
import moe.boundless.desktop.platform.HostOs
import org.junit.Assume.assumeTrue
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** What quitting does to the card when Discord is slow, over a real named pipe. Skipped where there are no Windows pipes. */
class DiscordExitTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val discord = FakeDiscord()

    @BeforeTest
    fun windowsOnly() {
        assumeTrue(HostOs.current == HostOs.Windows)
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        discord.close()
    }

    @Test
    fun `quitting is not held up by a Discord that never answers the handshake`() {
        discord.silent = true
        discord.start()
        // A step far longer than the exit may take, so only the exit's own limit can end the wait.
        val client =
            DiscordIpcClient(
                WindowsPipes,
                scope,
                pipeNames = listOf(discord.name),
                timing = DiscordTiming(stepMillis = STEP_MILLIS, pollMillis = 20, retryMillis = 100, stepPollMillis = 5),
            )
        runBlocking { client.setActivity(DiscordActivities.screen(DiscordAppScreen.Library)) }
        assertTrue(discord.await { discord.received.isNotEmpty() }, "the client is inside its handshake")
        val koin = koinApplication { modules(module { single { client } }) }.koin

        val started = System.nanoTime()
        DiscordExit.clear(koin)
        val millis = (System.nanoTime() - started) / NANOS_PER_MILLI

        assertTrue(millis < DiscordExit.EXIT_MILLIS + SLACK_MILLIS, "the exit took $millis ms")
        koin.close()
    }

    @Test
    fun `quitting with no bridge or client in the graph does nothing and does not throw`() {
        val koin = koinApplication { modules(module { }) }.koin

        DiscordExit.clear(koin)

        koin.close()
    }

    private companion object {
        const val STEP_MILLIS = 20_000L
        const val NANOS_PER_MILLI = 1_000_000L
        const val SLACK_MILLIS = 1_000L
    }
}
