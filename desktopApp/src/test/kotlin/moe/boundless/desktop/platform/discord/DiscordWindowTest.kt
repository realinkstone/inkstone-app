package moe.boundless.desktop.platform.discord

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.app.startDesktopGraph
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.HostOs
import moe.boundless.desktop.ui.DesktopEnvironment
import moe.boundless.desktop.ui.DesktopRoot
import moe.boundless.feature.settings.appearance.LookService
import moe.boundless.feature.shell.presence.DiscordIpc
import moe.boundless.ui.app.more.MoreLink
import org.junit.Assume.assumeTrue
import org.koin.dsl.module
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import moe.boundless.ui.app.more.MoreTags as HubTags

/**
 * The window of the app over the real object graph, a real folder and a fake wire, driven the way a person drives it: the tab in
 * front is a card from the first moment and follows every change, and the switch in More takes the card away and brings it back, also
 * when it is found through the settings search.
 */
@OptIn(ExperimentalTestApi::class, kotlin.io.path.ExperimentalPathApi::class)
class DiscordWindowTest {
    private val ipc = RecordingIpc()

    private fun withApp(block: ComposeUiTest.() -> Unit) =
        runComposeUiTest {
            assumeTrue(HostOs.current == HostOs.Windows)
            val root = Files.createTempDirectory("boundless-discord-window")
            val paths = DesktopPaths(root.resolve("Boundless"))
            val koin = startDesktopGraph(paths, desktopReportHeader())
            koin.loadModules(listOf(module { single<DiscordIpc> { ipc } }), allowOverride = true)
            val images = DesktopImageLoader(koin.get(), koin.get(), paths.cacheDirectory.resolve("images"))
            val shown = mutableStateOf(true)
            try {
                koin.get<LookService>().start(LookPlatform.Windows)
                val environment = DesktopEnvironment(koin, paths, images)
                setContent { if (shown.value) DesktopRoot(environment) }
                block()
            } finally {
                // The window goes first, so its state holders stop before the database they write to is closed.
                shown.value = false
                waitForIdle()
                images.close()
                koin.close()
                root.deleteRecursively()
            }
        }

    private fun ComposeUiTest.libraryReady() =
        waitUntil(timeoutMillis = LOAD_MILLIS) { onAllNodesWithText("Nothing saved yet").fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.cardIs(state: String) = waitUntil(timeoutMillis = LOAD_MILLIS) { ipc.last?.state == state }

    private fun ComposeUiTest.cleared(after: Int) = waitUntil(timeoutMillis = LOAD_MILLIS) { ipc.calls.size > after && ipc.last == null }

    @Test
    fun `the tab in front is the card from the start and follows every change of tab`() =
        withApp {
            libraryReady()
            cardIs("Library")
            assertEquals("Browsing", ipc.last?.details)

            onNodeWithText("Browse").performClick()
            cardIs("Browse")
            onNodeWithText("Search").performClick()
            cardIs("Search")
            assertEquals("Searching", ipc.last?.details)
            onNodeWithText("History").performClick()
            cardIs("History")
            onNodeWithText("More").performClick()
            cardIs("Settings")
            assertEquals("In", ipc.last?.details)
        }

    @Test
    fun `the switch in More takes the card away and brings it back`() =
        withApp {
            libraryReady()
            onNodeWithText("More").performClick()
            cardIs("Settings")
            val link = HubTags.link(MoreLink.ReadingActivity)
            waitUntil(timeoutMillis = LOAD_MILLIS) { onAllNodesWithTag(link).fetchSemanticsNodes().isNotEmpty() }

            val before = ipc.calls.size
            onNodeWithTag(HubTags.LIST).performScrollToNode(hasTestTag(link))
            onNodeWithTag(link).performClick()
            cleared(before)

            onNodeWithTag(link).performClick()
            cardIs("Settings")
        }

    private companion object {
        const val LOAD_MILLIS = 30_000L
    }
}
