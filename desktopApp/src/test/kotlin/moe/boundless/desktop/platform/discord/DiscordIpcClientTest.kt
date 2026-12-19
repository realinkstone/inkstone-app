package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.presence.DiscordActivities
import moe.boundless.core.model.presence.DiscordActivity
import moe.boundless.core.model.presence.DiscordAppScreen
import moe.boundless.desktop.platform.HostOs
import org.junit.Assume.assumeTrue
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The client against a fake Discord that listens on a named pipe of its own. No real Discord is involved: the protocol is the
 * published one, and the fake answers it the way Discord does. Skipped where there are no Windows pipes.
 */
class DiscordIpcClientTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fakes = mutableListOf<FakeDiscord>()
    private val journal = CopyOnWriteArrayList<String>()

    private val reading =
        DiscordActivities.reading(
            series = SeriesRef("asura", "solo"),
            title = "Solo Leveling",
            chapterLabel = "Chapter 1",
            sourceName = "Asura Scans",
            cover = "https://cdn.example/c.jpg",
            startedAtEpochSeconds = 1_700_000_000L,
        )
    private val library = DiscordActivities.screen(DiscordAppScreen.Library)

    @BeforeTest
    fun windowsOnly() {
        assumeTrue(HostOs.current == HostOs.Windows)
    }

    @AfterTest
    fun stop() {
        scope.cancel()
        fakes.forEach { it.close() }
    }

    private fun fake(start: Boolean = true): FakeDiscord {
        val discord = FakeDiscord()
        fakes += discord
        if (start) discord.start()
        return discord
    }

    private fun client(
        fake: FakeDiscord,
        retryMillis: Long = RETRY_MILLIS,
        pollMillis: Long = POLL_MILLIS,
    ) = DiscordIpcClient(
        connector = WindowsPipes,
        scope = scope,
        log = { journal += it },
        pipeNames = listOf("""\\.\pipe\boundless-test-discord-missing""", fake.name),
        processId = PID,
        timing = DiscordTiming(stepMillis = STEP_MILLIS, pollMillis = pollMillis, retryMillis = retryMillis, stepPollMillis = 5),
    )

    private fun show(
        client: DiscordIpcClient,
        activity: DiscordActivity,
    ) = runBlocking { client.setActivity(activity) }

    private fun activity(json: String) = Json.parseToJsonElement(json)

    @Test
    fun `the handshake names the application and the client waits for READY before it sends`() {
        val discord = fake()
        val client = client(discord)

        show(client, library)

        assertTrue(discord.await { discord.activities.isNotEmpty() }, "the activity arrives after the handshake")
        val handshake = discord.received.first()
        assertEquals(DiscordWire.Opcode.HANDSHAKE, handshake.opcode)
        assertEquals<Any?>(activity("""{"v":1,"client_id":"1541847098884886691"}"""), handshake.json)
        assertEquals(DiscordWire.Opcode.FRAME, discord.received[1].opcode)
        assertEquals(1, discord.connections)
    }

    @Test
    fun `an activity arrives as the exact SET_ACTIVITY command`() {
        val discord = fake()
        val client = client(discord)

        show(client, reading)

        assertTrue(discord.await { discord.activities.isNotEmpty() })
        val command = discord.received.last { it.opcode == DiscordWire.Opcode.FRAME }.json!!
        assertEquals("SET_ACTIVITY", DiscordWire.text(command, "cmd"))
        assertTrue(DiscordWire.text(command, "nonce").orEmpty().isNotEmpty())
        val args = command["args"] as JsonObject
        assertEquals(activity("$PID"), args["pid"])
        assertEquals(
            activity(
                """
                {"type":3,"details":"Reading Solo Leveling","state":"Chapter 1","instance":false,
                 "timestamps":{"start":1700000000},
                 "assets":{"large_image":"https://cdn.example/c.jpg","large_text":"Solo Leveling",
                           "small_image":"${DiscordActivities.APP_ICON_URL}","small_text":"Boundless via Asura Scans"},
                 "buttons":[{"label":"Read on Boundless","url":"boundless://series?ext=asura&manga=solo"},
                            {"label":"Download Boundless","url":"https://boundless.moe/download"}]}
                """.trimIndent(),
            ),
            args["activity"],
        )
    }

    @Test
    fun `every command carries a nonce of its own`() {
        val discord = fake()
        val client = client(discord)

        show(client, library)
        show(client, reading)

        assertTrue(discord.await { discord.activities.size == 2 })
        val nonces = discord.received.filter { it.opcode == DiscordWire.Opcode.FRAME }.map { DiscordWire.text(it.json!!, "nonce") }
        assertEquals(nonces.toSet().size, nonces.size)
    }

    @Test
    fun `a clear sends a null activity when connected`() {
        val discord = fake()
        val client = client(discord)
        show(client, library)
        assertTrue(discord.await { discord.activities.size == 1 })

        runBlocking { client.clearActivity() }

        assertTrue(discord.await { discord.activities.size == 2 })
        assertEquals(JsonNull, discord.activities.last())
    }

    @Test
    fun `a clear with no connection connects to nothing`() {
        val discord = fake()
        val client = client(discord)

        runBlocking { client.clearActivity() }
        Thread.sleep(SETTLE_MILLIS)

        assertEquals(0, discord.connections)
        assertTrue(discord.received.isEmpty())
    }

    @Test
    fun `a ping is answered with a pong that carries the same body`() {
        val discord = fake()
        val client = client(discord)
        show(client, library)
        assertTrue(discord.await { discord.activities.size == 1 })

        discord.ping("""{"nonce":"abc-123"}""")

        assertTrue(discord.await { discord.received.any { it.opcode == DiscordWire.Opcode.PONG } })
        assertEquals("""{"nonce":"abc-123"}""", discord.received.first { it.opcode == DiscordWire.Opcode.PONG }.text)
    }

    @Test
    fun `after Discord closes the pipe the next activity connects again`() {
        // No look at the pipe between calls, so it is the next call that finds the close frame and reconnects.
        val discord = fake()
        val client = client(discord, retryMillis = LONG_RETRY_MILLIS, pollMillis = LONG_RETRY_MILLIS)
        show(client, library)
        assertTrue(discord.await { discord.activities.size == 1 })

        discord.hangUp(sendClose = true)
        Thread.sleep(SETTLE_MILLIS)
        show(client, reading)

        assertTrue(discord.await { discord.connections == 2 }, "a second connection was made")
        assertTrue(discord.await { discord.activities.size == 2 })
        assertEquals("\"Reading Solo Leveling\"", (discord.activities.last() as JsonObject)["details"].toString())
    }

    @Test
    fun `a pipe that drops without a close frame is noticed at the next call`() {
        val discord = fake()
        val client = client(discord, retryMillis = LONG_RETRY_MILLIS, pollMillis = LONG_RETRY_MILLIS)
        show(client, library)
        assertTrue(discord.await { discord.activities.size == 1 })

        discord.hangUp(sendClose = false)
        Thread.sleep(SETTLE_MILLIS)
        show(client, reading)

        assertTrue(discord.await { discord.connections == 2 })
        assertTrue(discord.await { discord.activities.size == 2 })
        assertEquals("\"Reading Solo Leveling\"", (discord.activities.last() as JsonObject)["details"].toString())
    }

    @Test
    fun `with no Discord running nothing is thrown, logged or connected`() {
        val discord = fake(start = false)
        val client = client(discord)

        show(client, library)
        show(client, reading)
        runBlocking { client.clearActivity() }
        runBlocking { client.shutdown(SHUTDOWN_MILLIS) }

        assertTrue(journal.isEmpty())
        assertEquals(0, discord.connections)
    }

    @Test
    fun `a Discord that starts later gets the latest activity`() {
        val discord = fake(start = false)
        val client = client(discord, retryMillis = RETRY_MILLIS)
        show(client, library)
        show(client, reading)
        Thread.sleep(SETTLE_MILLIS)
        assertEquals(0, discord.connections)

        discord.start()

        assertTrue(discord.await { discord.activities.isNotEmpty() }, "the card appears once Discord is there")
        assertEquals(1, discord.activities.size)
        assertEquals("\"Reading Solo Leveling\"", (discord.activities.single() as JsonObject)["details"].toString())
    }

    @Test
    fun `a card cleared before Discord starts is not shown when it does`() {
        val discord = fake(start = false)
        val client = client(discord)
        show(client, library)
        runBlocking { client.clearActivity() }
        Thread.sleep(SETTLE_MILLIS)

        discord.start()
        Thread.sleep(SETTLE_MILLIS * 2)

        assertEquals(0, discord.connections)
    }

    @Test
    fun `the activity is sent again after a reconnect without a new call`() {
        val discord = fake()
        val client = client(discord, retryMillis = RETRY_MILLIS)
        show(client, reading)
        assertTrue(discord.await { discord.activities.size == 1 })

        discord.hangUp(sendClose = true)

        assertTrue(discord.await { discord.connections == 2 }, "the client found the restarted Discord by itself")
        assertTrue(discord.await { discord.activities.size == 2 })
        assertEquals(discord.activities[0], discord.activities[1])
    }

    @Test
    fun `a refused command goes to the journal once`() {
        val discord = fake().also { it.refuse = "Invalid asset" }
        val client = client(discord)

        show(client, library)
        assertTrue(discord.await { discord.activities.size == 1 })
        show(client, reading)
        assertTrue(discord.await { discord.activities.size == 2 })

        assertTrue(discord.await { journal.isNotEmpty() })
        Thread.sleep(SETTLE_MILLIS)
        assertEquals(listOf("Discord presence: SET_ACTIVITY rejected: Invalid asset"), journal.toList())
    }

    @Test
    fun `shutting down takes the card away and closes the pipe`() {
        val discord = fake()
        val client = client(discord)
        show(client, reading)
        assertTrue(discord.await { discord.activities.size == 1 })

        runBlocking { client.shutdown(SHUTDOWN_MILLIS) }

        assertTrue(discord.await { discord.activities.size == 2 })
        assertEquals(JsonNull, discord.activities.last())
        show(client, library)
        Thread.sleep(SETTLE_MILLIS)
        assertEquals(2, discord.activities.size, "a client that shut down sends nothing more")
    }

    private companion object {
        const val PID = 4242L
        const val STEP_MILLIS = 1_000L
        const val POLL_MILLIS = 20L
        const val RETRY_MILLIS = 100L
        const val LONG_RETRY_MILLIS = 600_000L
        const val SETTLE_MILLIS = 400L
        const val SHUTDOWN_MILLIS = 2_000L
    }
}
