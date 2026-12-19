package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.library.ReadingSession
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.presence.DiscordAppScreen
import moe.boundless.core.model.presence.DiscordCovers
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.feature.reader.platform.ReadingPresence
import moe.boundless.feature.security.safety.SafetySurfaceOffers
import moe.boundless.feature.shell.presence.CoverVetter
import moe.boundless.feature.shell.presence.DiscordIpc
import moe.boundless.feature.shell.presence.DiscordPresenceService
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.module

/** Which Discord card each tab shows while no reader is open (the Mac `DiscordScreens`). The tabs the Flutter app lacks read as the Library. */
internal object DiscordScreens {
    fun of(tab: AppTab): DiscordAppScreen =
        when (tab) {
            AppTab.Library, AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community -> DiscordAppScreen.Library
            AppTab.Browse -> DiscordAppScreen.Browse
            AppTab.Search -> DiscordAppScreen.Search
            AppTab.History -> DiscordAppScreen.History
            AppTab.More -> DiscordAppScreen.Settings
        }
}

/**
 * What Discord Rich Presence asks of the window (the Mac `DiscordPlatformBridge`): the shell reports the tab in front. A report never
 * waits, so the UI thread is not held by a slow Discord, and only the latest of several quick ones is sent, in order.
 */
internal class DiscordPlatformBridge(
    private val service: DiscordPresenceService,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val screens = Channel<DiscordAppScreen>(Channel.CONFLATED)

    init {
        scope.launch {
            // Waking the service makes it follow the switch from here on, as the Mac does when it hands over its delegate.
            runDetached(onFailure = {}) { service.stopReading() }
            for (screen in screens) runDetached(onFailure = {}) { service.screen(screen) }
        }
    }

    /** The reader is on [tab]. Returns at once. */
    fun screen(tab: AppTab) {
        screens.trySend(DiscordScreens.of(tab))
    }

    /** The window is closing: no more reports. */
    fun close() {
        screens.close()
    }
}

/**
 * Takes the card off the profile when the app ends, whichever way it ends (the window's close button, Quit from the tray, the end of
 * the downloads that kept it in the tray): they all leave the window loop. It never waits longer than [EXIT_MILLIS], so quitting is
 * never slowed. A second launch exits before it has a graph, so it never held a card to take away.
 */
internal object DiscordExit {
    const val EXIT_MILLIS = 1_500L

    fun clear(koin: Koin) {
        runCatching { koin.getOrNull<DiscordPlatformBridge>()?.close() }
        val client = runCatching { koin.getOrNull<DiscordIpcClient>() }.getOrNull() ?: return
        runCatching { runBlocking { client.shutdown(EXIT_MILLIS) } }
    }
}

/** The reader's presence seam over the shared service: a chapter on screen is a card, the reader closing is the tab underneath. */
internal class ServiceReadingPresence(
    private val service: DiscordPresenceService,
) : ReadingPresence {
    override suspend fun reading(session: ReadingSession) {
        service.reading(session)
    }

    override suspend fun stopped() {
        service.stopReading()
    }
}

/**
 * Asks for the cover the way Discord's media proxy will: a plain request with no cookies and no referer, a range of one byte. Only a
 * 200 or 206 answer with an image type counts, so a hotlink protected or non image address shows the app icon instead of a "?" tile.
 */
internal class TransportCoverVetter(
    private val transport: HttpTransport,
) : CoverVetter {
    override suspend fun vet(url: String): Boolean {
        val request =
            TransportRequest(
                method = "GET",
                url = url,
                headers = mapOf("User-Agent" to "Discordbot/2.0", "Range" to "bytes=0-0"),
                timeoutMillis = TIMEOUT_MILLIS,
            )
        val response = (transport.execute(request) as? Outcome.Success)?.value ?: return false
        val type =
            response.headers["content-type"]
                ?.substringBefore(';')
                ?.trim()
                ?.lowercase()
        return (response.status == OK || response.status == PARTIAL) && type != null && type in DiscordCovers.okTypes
    }

    private companion object {
        const val TIMEOUT_MILLIS = 6_000L
        const val OK = 200
        const val PARTIAL = 206
    }
}

/**
 * The Windows half of Discord: the wire is the pipe client's, the decisions are the shared service's. Listed after the shell, reader
 * and security feature modules, so the wire, the vetter, the presence seam and the Source Safety offer replace their quiet defaults.
 * Off Windows there are no pipes, so none of it does anything and the Source Safety page lists no Discord level. With Discord not
 * running, everything stays quiet.
 */
internal fun discordPlatformModule(connector: PipeConnector = WindowsPipes.forHost()): Module =
    module {
        single {
            val errors = get<ErrorLog>()
            DiscordIpcClient(
                connector,
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
                log = { errors.record(it, LogLevel.Warning) },
            )
        }
        single<DiscordIpc> { get<DiscordIpcClient>() }
        single<CoverVetter> { TransportCoverVetter(get()) }
        single<ReadingPresence> { ServiceReadingPresence(get()) }
        single { DiscordPlatformBridge(get()) }
        single { SafetySurfaceOffers(flowOf(listOfNotNull(SafetySurface.DiscordPresence.takeIf { connector !== NoPipes }))) }
    }
