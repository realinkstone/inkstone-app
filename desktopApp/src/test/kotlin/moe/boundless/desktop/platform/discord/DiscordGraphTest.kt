package moe.boundless.desktop.platform.discord

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.DiscordPresencePreferences
import moe.boundless.desktop.TestMain
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.HostOs
import moe.boundless.feature.reader.platform.ReadingPresence
import moe.boundless.feature.security.safety.SafetySurfaceOffers
import moe.boundless.feature.security.safety.SourceSafetyViewModel
import moe.boundless.feature.shell.presence.CoverVetter
import moe.boundless.feature.shell.presence.DiscordIpc
import moe.boundless.feature.shell.presence.DiscordPresenceService
import org.junit.Assume.assumeTrue
import org.koin.core.Koin
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The production object graph started the way the app starts it, with the Discord pieces of Windows in it: that they replace the
 * quiet defaults of the shared modules, and then the card, the switch and the exit through the real pipe client to a fake Discord.
 */
@OptIn(ExperimentalCoroutinesApi::class, kotlin.io.path.ExperimentalPathApi::class)
class DiscordGraphTest {
    private lateinit var root: Path
    private lateinit var koin: Koin
    private val stores = mutableListOf<ViewModelStore>()
    private val scopes = mutableListOf<CoroutineScope>()
    private val fakes = mutableListOf<FakeDiscord>()

    @BeforeTest
    fun start() {
        TestMain.set()
        root = Files.createTempDirectory("boundless-discord")
        koin = startDesktopGraph(DesktopPaths(root.resolve("Boundless")), desktopReportHeader())
    }

    @AfterTest
    fun stop() {
        stores.forEach { it.clear() }
        scopes.forEach { it.cancel() }
        fakes.forEach { it.close() }
        koin.close()
        TestMain.reset()
        repeat(DELETE_TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < DELETE_TRIES - 1) Thread.sleep(DELETE_WAIT_MILLIS)
        }
    }

    @Test
    fun `the graph resolves the Windows pieces, not the quiet defaults of the shared modules`() {
        val ipc = koin.get<DiscordIpc>()

        assertIs<DiscordIpcClient>(ipc)
        assertSame(ipc, koin.get<DiscordIpcClient>(), "the wire and the client the exit shuts down are one")
        assertIs<TransportCoverVetter>(koin.get<CoverVetter>())
        assertIs<ServiceReadingPresence>(koin.get<ReadingPresence>())
        koin.get<DiscordPresenceService>()
        koin.get<DiscordPlatformBridge>()
    }

    @Test
    fun `the Source Safety page of the graph lists the Discord level first`() =
        runBlocking {
            assumeTrue(HostOs.current == HostOs.Windows)
            assertEquals(listOf(SafetySurface.DiscordPresence), koin.get<SafetySurfaceOffers>().extra.first())
            val store = ViewModelStore().also(stores::add)
            val factory = viewModelFactory { addInitializer(SourceSafetyViewModel::class) { koin.get() } }
            val page = ViewModelProvider.create(store, factory)[SourceSafetyViewModel::class]

            val state = withTimeout(20.seconds) { page.state.first { it.isLoaded } }

            assertEquals(SafetySurface.DiscordPresence, state.surfaces.first().surface)
        }

    @Test
    fun `a tab card, the switch and the exit reach Discord through the real client`() {
        assumeTrue(HostOs.current == HostOs.Windows)
        val discord = FakeDiscord().start().also(fakes::add)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        // Aimed at the fake pipe, so a test never meets a Discord that runs on the machine.
        koin.loadModules(
            listOf(
                module {
                    single {
                        DiscordIpcClient(
                            WindowsPipes,
                            scope,
                            pipeNames = listOf(discord.name),
                            timing = DiscordTiming(stepMillis = 1_000, pollMillis = 20, retryMillis = 100, stepPollMillis = 5),
                        )
                    }
                },
            ),
            allowOverride = true,
        )
        val bridge = koin.get<DiscordPlatformBridge>()
        val preferences = koin.get<DiscordPresencePreferences>()

        bridge.screen(AppTab.Browse)
        assertTrue(discord.await { stateOf(discord.activities.lastOrNull()) == "Browse" }, "the tab card shows")

        bridge.screen(AppTab.History)
        assertTrue(discord.await { stateOf(discord.activities.lastOrNull()) == "History" }, "a change of tab shows the new card")

        runBlocking { preferences.setEnabled(false) }
        assertTrue(discord.await { discord.activities.lastOrNull() == JsonNull }, "switching off takes the card away")

        runBlocking { preferences.setEnabled(true) }
        assertTrue(discord.await { stateOf(discord.activities.lastOrNull()) == "History" }, "switching on shows the card again")

        val started = System.nanoTime()
        DiscordExit.clear(koin)
        val millis = (System.nanoTime() - started) / NANOS_PER_MILLI

        assertTrue(discord.await { discord.activities.lastOrNull() == JsonNull }, "the exit takes the card away")
        assertTrue(millis < DiscordExit.EXIT_MILLIS + SLACK_MILLIS, "the exit took $millis ms")
    }

    private fun stateOf(activity: JsonElement?): String? = (activity as? JsonObject)?.let { DiscordWire.text(it, "state") }

    private companion object {
        const val DELETE_TRIES = 5
        const val DELETE_WAIT_MILLIS = 200L
        const val NANOS_PER_MILLI = 1_000_000L
        const val SLACK_MILLIS = 1_000L
    }
}
