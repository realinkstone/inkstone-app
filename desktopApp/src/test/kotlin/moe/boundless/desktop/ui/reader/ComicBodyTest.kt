package moe.boundless.desktop.ui.reader

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.reader.comic.ComicBody
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ComicBodyTest {
    /** The body on screen and the way to hand it a command, as the holder does. */
    private class Screen(
        private val command: (ReaderCommandRequest?) -> Unit,
    ) {
        fun send(
            id: Long,
            command: ReaderCommand,
        ) = this.command(ReaderCommandRequest(id, command))
    }

    private fun ComposeUiTest.show(
        world: ComicWorld,
        book: ComicBook,
        settings: ComicReaderSettings,
        window: DpSize = DpSize(900.dp, 600.dp),
    ): Screen {
        var command by mutableStateOf<ReaderCommandRequest?>(null)
        setContent {
            Themed {
                CompositionLocalProvider(LocalKoin provides world.koin) {
                    ComicBody(
                        book = book,
                        settings = settings,
                        command = command,
                        autoScroll = ReaderAutoScroll(),
                        chromeVisible = true,
                        resume = null,
                        onEvent = { world.events += it },
                        modifier = Modifier.size(window),
                    )
                }
            }
        }
        return Screen { command = it }
    }

    private fun ComicWorld.lastViewport(): ReaderEvent.ComicViewport? = all<ReaderEvent.ComicViewport>().lastOrNull()

    @Test
    fun `the first pages decode and the strip reports where it is`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                show(world, world.book(), world.strip())

                waitUntil(timeoutMillis = LOAD_MILLIS) {
                    world.all<ReaderEvent.PageDecoded>().any { it.page == 0 } &&
                        world.lastViewport() != null
                }

                val decoded = world.all<ReaderEvent.PageDecoded>().first { it.page == 0 }
                assertEquals("c1", decoded.chapterId)
                assertEquals(0, decoded.page)
                assertEquals(800.0 / 1200.0, decoded.aspect, 0.001)
                val report = assertNotNull(world.lastViewport())
                assertEquals("c1", report.chapterId)
                assertEquals(0, report.cellCount)
                assertTrue(report.extent > 0.0, "a six page strip scrolls")
                shot("reader-strip")
            }
        }

    @Test
    fun `the wheel scrolls the strip and the report follows it`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                show(world, world.book(), world.strip())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                val before = world.lastViewport()!!.offset

                onNodeWithContentDescription("Comic pages").performMouseInput { moveTo(Offset(300f, 300f)) }
                onNodeWithContentDescription("Comic pages").performMouseInput { scroll(delta = 12f) }
                waitUntil(timeoutMillis = LOAD_MILLIS) { (world.lastViewport()?.offset ?: 0.0) > before + 100.0 }

                assertTrue(world.lastViewport()!!.offset > before)
            }
        }

    @Test
    fun `a command to the end shows the end of the chapter and its next card`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.book(), world.strip())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }

                screen.send(1, ReaderCommand.ScrollToFraction("c1", 1.0))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.CommandHandled>().any { it.id == 1L } }
                waitForIdle()

                onNodeWithText("End of Chapter 1").assertExists()
                onNodeWithText("Next: Chapter 2").performClick()
                // The event is sent from the click handler, so wait for it instead of reading the list at once on a loaded machine.
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.events.any { it == ReaderEvent.NextChapter } }
                assertTrue(world.events.any { it == ReaderEvent.NextChapter })
                shot("reader-strip-end")
            }
        }

    @Test
    fun `the last chapter of a series ends the strip with a plain sentence`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.book(endsSeries = true), world.strip())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }

                screen.send(1, ReaderCommand.ScrollToFraction("c1", 1.0))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.CommandHandled>().any { it.id == 1L } }
                waitForIdle()

                onNodeWithText("End of series").assertExists()
            }
        }

    @Test
    fun `a landing puts the strip on the page and is answered once`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                show(world, world.book(ReaderLanding(7, "c1", page = 3, fraction = null)), world.strip())

                waitUntil(timeoutMillis = LOAD_MILLIS) {
                    world.all<ReaderEvent.LandingHandled>().isNotEmpty() &&
                        world.lastViewport()?.page == 3
                }

                assertEquals(listOf(7L), world.all<ReaderEvent.LandingHandled>().map { it.id })
                assertEquals(3, world.lastViewport()?.page)
            }
        }

    @Test
    fun `a click on the pages is a tap for the holder with its place in the window`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                show(world, world.book(), world.strip())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.PageDecoded>().isNotEmpty() }

                onNodeWithContentDescription("Comic pages").performMouseInput { click(Offset(450f, 300f)) }
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.Tap>().isNotEmpty() }

                val tap = world.all<ReaderEvent.Tap>().first()
                assertEquals(0.5, tap.x, 0.05)
                assertEquals("c1", tap.chapterId)
                assertEquals(0, tap.page)
                assertEquals(false, tap.secondary)
            }
        }

    @Test
    fun `a right click is a secondary tap`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                show(world, world.book(), world.strip())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.PageDecoded>().isNotEmpty() }

                onNodeWithContentDescription("Comic pages").performMouseInput { rightClick(Offset(450f, 300f)) }
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.Tap>().isNotEmpty() }

                assertTrue(world.all<ReaderEvent.Tap>().first().secondary)
            }
        }

    @Test
    fun `Ctrl and the wheel zoom the strip, which then reaches its end sooner`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                show(world, world.book(), world.strip())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                val before = world.lastViewport()!!.extent

                onNodeWithContentDescription("Comic pages").performMouseInput { moveTo(Offset(450f, 300f)) }
                onNodeWithContentDescription("Comic pages").performKeyInput { keyDown(Key.CtrlLeft) }
                onNodeWithContentDescription("Comic pages").performMouseInput { scroll(delta = -5f) }
                onNodeWithContentDescription("Comic pages").performKeyInput { keyUp(Key.CtrlLeft) }
                waitUntil(timeoutMillis = LOAD_MILLIS) { (world.lastViewport()?.extent ?: 0.0) > before + 50.0 }

                assertTrue(world.lastViewport()!!.extent > before)
            }
        }

    @Test
    fun `a paged comic reports its cell and turns when told`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.book(), world.paged(), PORTRAIT)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                val first = world.lastViewport()!!
                assertEquals(0, first.cell)
                assertEquals(6, first.cellCount)

                screen.send(1, ReaderCommand.TurnPage(forward = true))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.cell == 1 }

                assertEquals(1, world.lastViewport()?.page)
                shot("reader-paged")
            }
        }

    @Test
    fun `right to left reads the pages in the same order`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.book(), world.paged(moe.boundless.core.model.reader.ComicReadingMode.PagedRtl), PORTRAIT)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }

                screen.send(1, ReaderCommand.TurnPage(forward = true))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.cell == 1 }

                assertEquals(1, world.lastViewport()?.page)
            }
        }

    @Test
    fun `a page taller than the window is read down in steps before the page turns`() =
        runComposeUiTest {
            ComicWorld(pages = 3, width = 800, height = 2400).use { world ->
                val screen = show(world, world.book(), world.paged(), PORTRAIT)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.PageDecoded>().isNotEmpty() }
                waitForIdle()

                screen.send(1, ReaderCommand.TurnPage(forward = true))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.CommandHandled>().any { it.id == 1L } }
                waitForIdle()

                // The page is panned, not turned: the cell is still the first.
                assertEquals(0, world.lastViewport()?.cell)
            }
        }

    @Test
    fun `a jump command shows the page of a paged comic`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.book(), world.paged(), PORTRAIT)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }

                screen.send(1, ReaderCommand.ShowPage("c1", 4))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.cell == 4 }

                assertEquals(4, world.lastViewport()?.page)
            }
        }

    private companion object {
        const val LOAD_MILLIS = 20_000L
        val PORTRAIT = DpSize(450.dp, 700.dp)
    }
}
