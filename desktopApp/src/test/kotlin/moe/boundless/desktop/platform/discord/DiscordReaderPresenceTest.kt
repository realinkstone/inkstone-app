package moe.boundless.desktop.platform.discord

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.security.SafetyHideLevel
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.DiscordPresencePreferences
import moe.boundless.core.preferences.SourceSafetyPreferences
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.desktop.TestMain
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.reader.ReaderSessions
import moe.boundless.desktop.ui.series.SeriesWorld
import moe.boundless.feature.shell.presence.DiscordIpc
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The real object graph of the app with a fake wire: the desktop readers go through the shared reader holder, so a chapter on screen
 * is a card, closing the reader brings the tab card back, and a reader in incognito shows nothing. Comics and novels alike.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscordReaderPresenceTest {
    private lateinit var world: SeriesWorld
    private lateinit var sessions: ReaderSessions
    private val ipc = RecordingIpc()
    private val open = mutableListOf<Route.Reader>()

    @BeforeTest
    fun start() {
        TestMain.set()
        world = SeriesWorld()
        world.koin.loadModules(listOf(module { single<DiscordIpc> { ipc } }), allowOverride = true)
        sessions = ReaderSessions(world.koin)
    }

    @AfterTest
    fun stop() {
        open.forEach(sessions::close)
        world.close()
        TestMain.reset()
    }

    private fun comic() {
        world.client.pagesHandler = { _, _, _ ->
            Outcome.Success(
                ChapterContent(pages = listOf("http://127.0.0.1:9/1.png", "http://127.0.0.1:9/2.png"), headers = null, text = null),
            )
        }
    }

    private fun novel() {
        world.client.pagesHandler = { _, _, _ ->
            Outcome.Success(ChapterContent(pages = emptyList(), headers = null, text = "<p>Once upon a time, a clerk found a throne.</p>"))
        }
    }

    private fun tab(tab: AppTab) {
        world.koin.get<DiscordPlatformBridge>().screen(tab)
    }

    private fun isCard(words: String): Boolean = ipc.last?.details == words

    // The source is Mature and the Discord level hides Mature and Unrestricted titles.
    private fun hideOnDiscord() =
        runBlocking {
            world.koin.get<InstalledSourceRepository>().setRatingOverride("alpha", SourceContentRating.Mature)
            world.koin
                .get<SourceSafetyPreferences>()
                .update { it.withLevel(SafetySurface.DiscordPresence, SafetyHideLevel.MatureAndRestricted) }
        }

    private fun reader(chapter: String) = Route.Reader("alpha", "m1", chapter).also { open += it }

    @Test
    fun `the tab in front is a card until a chapter opens`() {
        tab(AppTab.Browse)

        assertTrue(ipc.await { isCard("Browsing sources") }, "the Browse card shows")
        tab(AppTab.More)
        assertTrue(ipc.await { isCard("In Settings") }, "More reads as Settings")
    }

    @Test
    fun `a comic chapter on screen is a card and closing the reader brings the tab card back`() {
        comic()
        tab(AppTab.Library)
        assertTrue(ipc.await { isCard("In the Library") })

        sessions.holder(reader("c3"))

        assertTrue(ipc.await { ipc.last?.details?.startsWith("Reading") == true }, "the chapter shows")
        assertEquals("Reading The Demon King's Friend", ipc.last?.details)
        assertEquals("Chapter 3", ipc.last?.state)
        assertTrue(ipc.last?.startedAtEpochSeconds != null, "the card counts the time since the title opened")

        sessions.close(reader("c3"))

        assertTrue(ipc.await { isCard("In the Library") }, "the tab card is back")
        assertNull(ipc.last?.startedAtEpochSeconds)
    }

    @Test
    fun `a novel chapter is a card in the same way`() {
        novel()
        tab(AppTab.Search)
        assertTrue(ipc.await { isCard("Searching") })

        sessions.holder(reader("c2"))

        assertTrue(ipc.await { ipc.last?.state == "Chapter 2" }, "the novel chapter shows")
        sessions.close(reader("c2"))
        assertTrue(ipc.await { isCard("Searching") })
    }

    @Test
    fun `no card shows while history is paused`() {
        comic()
        tab(AppTab.Library)
        assertTrue(ipc.await { isCard("In the Library") })
        world.koin.get<IncognitoSession>().set(true)

        sessions.holder(reader("c4"))
        Thread.sleep(QUIET_MILLIS)

        assertTrue(ipc.calls.none { it?.details?.startsWith("Reading") == true }, "incognito keeps the title off Discord")
        assertEquals("In the Library", ipc.last?.details)
    }

    @Test
    fun `a title the Discord level of Source Safety hides shows the tab card and nothing of the title`() {
        comic()
        tab(AppTab.Library)
        assertTrue(ipc.await { isCard("In the Library") })
        hideOnDiscord()

        sessions.holder(reader("c6"))
        Thread.sleep(QUIET_MILLIS)

        assertTrue(ipc.calls.none { it?.details?.startsWith("Reading") == true }, "a hidden title is never shown")
        assertEquals("In the Library", ipc.last?.details)
    }

    @Test
    fun `raising the Discord level while a chapter is on screen takes the title off`() {
        comic()
        tab(AppTab.Library)
        assertTrue(ipc.await { isCard("In the Library") })
        sessions.holder(reader("c7"))
        assertTrue(ipc.await { ipc.last?.details?.startsWith("Reading") == true }, "the chapter shows")

        hideOnDiscord()

        assertTrue(ipc.await { isCard("In the Library") }, "the tab card is back")
    }

    @Test
    fun `turning the switch off clears the card and the reader shows nothing`() {
        comic()
        tab(AppTab.Library)
        assertTrue(ipc.await { isCard("In the Library") })

        runBlocking { world.koin.get<DiscordPresencePreferences>().setEnabled(false) }
        assertTrue(ipc.await { ipc.last == null }, "the card is taken away")
        sessions.holder(reader("c5"))
        Thread.sleep(QUIET_MILLIS)

        assertNull(ipc.last)
    }

    private companion object {
        const val QUIET_MILLIS = 1_500L
    }
}
