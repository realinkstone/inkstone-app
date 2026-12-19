package moe.boundless.desktop.ui.reader

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.reader.comic.ComicBody
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.comic.flow.StitchedStrip
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Infinite Scroll on Windows: the long strip with a second chapter stitched on below the first, as the shared flow does when the
 * reader nears the end. The strip is the real one, drawn and scrolled; the book is swapped under it the way the holder swaps it.
 */
@OptIn(ExperimentalTestApi::class)
class ComicBodyStitchTest {
    private class Screen(
        private val setBook: (ComicBook) -> Unit,
        private val setCommand: (ReaderCommandRequest?) -> Unit,
    ) {
        fun book(book: ComicBook) = setBook(book)

        fun send(
            id: Long,
            command: ReaderCommand,
        ) = setCommand(ReaderCommandRequest(id, command))
    }

    private fun infinite(transition: Boolean = true): ComicReaderSettings =
        ComicReaderSettings(
            readingMode = moe.boundless.core.model.reader.ComicReadingMode.LongStrip,
            chapterNavigation = ChapterNavigationSettings(mode = ChapterNavigationMode.InfiniteScroll),
            alwaysShowChapterTransition = transition,
        )

    private fun ComicWorld.one(): ComicBook = ComicBook(listOf(chapter("c1")), null)

    private fun ComicWorld.two(): ComicBook = ComicBook(listOf(chapter("c1"), chapter("c2")), null)

    private fun ComicWorld.three(): ComicBook = ComicBook(listOf(chapter("c1"), chapter("c2"), chapter("c3")), null)

    private fun ComposeUiTest.show(
        world: ComicWorld,
        first: ComicBook,
        settings: ComicReaderSettings,
    ): Screen {
        var book by mutableStateOf(first)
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
                        modifier = Modifier.size(DpSize(900.dp, 600.dp)),
                    )
                }
            }
        }
        return Screen({ book = it }, { command = it })
    }

    private fun ComicWorld.lastViewport(): ReaderEvent.ComicViewport? = all<ReaderEvent.ComicViewport>().lastOrNull()

    private fun ComposeUiTest.handled(
        world: ComicWorld,
        id: Long,
    ) {
        waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.CommandHandled>().any { it.id == id } }
        waitForIdle()
    }

    /** Nudges the strip down by wheel notches so the row at the foot of the window comes up into it. */
    private fun ComposeUiTest.nudge(notches: Float = 3f) {
        onNodeWithContentDescription("Comic pages").performMouseInput { moveTo(Offset(300f, 300f)) }
        onNodeWithContentDescription("Comic pages").performMouseInput { scroll(delta = notches) }
        waitForIdle()
    }

    /** The strip's offset once it has stopped moving: the same on two reads with the screen idle between them. */
    private fun ComposeUiTest.settled(world: ComicWorld): Double {
        var last = world.lastViewport()!!.offset
        repeat(40) {
            Thread.sleep(100)
            waitForIdle()
            val now = world.lastViewport()!!.offset
            if (now == last) return now
            last = now
        }
        return last
    }

    private fun ComposeUiTest.dividerShown(sentence: String): Boolean =
        onAllNodes(hasContentDescription(sentence)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `a chapter stitched on keeps the reader exactly where they were`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.one(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.send(1, ReaderCommand.ScrollToFraction("c1", 0.5))
                handled(world, 1)
                // The jump first lands on estimated page sizes and settles once the real ones are learned: take the settled offset.
                val before = settled(world)
                assertTrue(before > 0.0, "the strip moved to the middle of the chapter")

                screen.book(world.two())
                waitForIdle()
                // Whatever the strip reports after the stitch, it must not have jumped: the new rows are all below the reader.
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                assertEquals("c1", world.lastViewport()!!.chapterId)
                assertEquals(before, world.lastViewport()!!.offset, 1.0, "the offset did not move when the chapter was added")
            }
        }

    @Test
    fun `the end block of the first chapter becomes the divider with the next chapter's name`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.one(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.send(1, ReaderCommand.ScrollToFraction("c1", 1.0))
                handled(world, 1)
                onNodeWithText("End of Chapter 1").assertExists()

                screen.book(world.two())
                waitForIdle()
                screen.send(2, ReaderCommand.ScrollToFraction("c1", 1.0))
                handled(world, 2)

                val sentence = StitchedStrip.dividerText("Chapter 1", "Chapter 2")
                settled(world)
                // A wheel notch is the system's distance and the strip has just settled on learned sizes: step until the break shows.
                var steps = 0
                while (!dividerShown(sentence) && steps++ < 40) nudge(1f)
                assertTrue(dividerShown(sentence), "the divider with the next chapter's name came into view")
                onNodeWithText("Next: Chapter 2").assertDoesNotExist()
            }
        }

    @Test
    fun `with chapter transitions off the chapters join with no divider`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.two(), infinite(transition = false))
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.send(1, ReaderCommand.ScrollToFraction("c1", 1.0))
                handled(world, 1)
                nudge()
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.PageDecoded>().any { it.chapterId == "c2" } }

                assertTrue(!dividerShown(StitchedStrip.dividerText("Chapter 1", "Chapter 2")))
            }
        }

    @Test
    fun `scrolling into the stitched chapter names it in the report with its own range`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.two(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                assertEquals("c1", world.lastViewport()!!.chapterId)

                screen.send(1, ReaderCommand.ScrollToFraction("c2", 0.5))
                handled(world, 1)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.chapterId == "c2" }

                val report = world.lastViewport()!!
                assertEquals("c2", report.chapterId)
                assertTrue(report.chapterStart > 0.0, "the second chapter starts below the top of the strip")
                assertTrue(report.chapterExtent > 0.0, "the report carries the chapter's own extent")
                // Half way down chapter 2 reads as about half, not as the share of the whole strip.
                val share = (report.offset - report.chapterStart) / report.chapterExtent
                assertEquals(0.5, share, 0.05)
            }
        }

    @Test
    fun `scrolling back up returns the report to the first chapter`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.two(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.send(1, ReaderCommand.ScrollToFraction("c2", 0.5))
                handled(world, 1)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.chapterId == "c2" }

                screen.send(2, ReaderCommand.ScrollToFraction("c1", 0.25))
                handled(world, 2)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.chapterId == "c1" }

                assertEquals("c1", world.lastViewport()!!.chapterId)
                assertEquals(0.25, world.lastViewport()!!.let { (it.offset - it.chapterStart) / it.chapterExtent }, 0.05)
            }
        }

    @Test
    fun `pages of the stitched chapter decode and are named by their own chapter`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.two(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.send(1, ReaderCommand.ScrollToFraction("c2", 0.0))
                handled(world, 1)

                waitUntil(timeoutMillis = LOAD_MILLIS) { world.all<ReaderEvent.PageDecoded>().any { it.chapterId == "c2" } }
                val decoded = world.all<ReaderEvent.PageDecoded>().filter { it.chapterId == "c2" }
                assertTrue(decoded.isNotEmpty())
                assertTrue(decoded.all { it.page in 0 until world.refs.size })
            }
        }

    @Test
    fun `a command to a page of the stitched chapter lands in that chapter`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.two(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }

                screen.send(1, ReaderCommand.ShowPage("c2", 3))
                handled(world, 1)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.chapterId == "c2" }

                assertEquals("c2", world.lastViewport()!!.chapterId)
                assertEquals(3, world.lastViewport()!!.page)
            }
        }

    @Test
    fun `three chapters stitched in turn each keep their rows and the reader's place`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.one(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.book(world.two())
                waitForIdle()
                screen.send(1, ReaderCommand.ScrollToFraction("c2", 0.5))
                handled(world, 1)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.chapterId == "c2" }
                val before = world.lastViewport()!!

                screen.book(world.three())
                waitForIdle()
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }

                val after = world.lastViewport()!!
                // Pages above the reader learn their real size and the strip re-anchors, so the offset may shift a little; the place
                // the reader is at, the page and the distance from the chapter's top, must not.
                assertEquals("c2", after.chapterId)
                assertEquals(before.page, after.page)
                assertEquals(before.offset - before.chapterStart, after.offset - after.chapterStart, 150.0)
                screen.send(2, ReaderCommand.ScrollToFraction("c3", 0.5))
                handled(world, 2)
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport()?.chapterId == "c3" }
                assertNotEquals(after.chapterStart, world.lastViewport()!!.chapterStart)
            }
        }

    @Test
    fun `the last stitched chapter still ends with its own end block`() =
        runComposeUiTest {
            ComicWorld().use { world ->
                val screen = show(world, world.two(), infinite())
                waitUntil(timeoutMillis = LOAD_MILLIS) { world.lastViewport() != null }
                screen.send(1, ReaderCommand.ScrollToFraction("c2", 1.0))
                handled(world, 1)

                onNodeWithText("End of Chapter 2").assertExists()
            }
        }

    private companion object {
        const val LOAD_MILLIS = 20_000L
    }
}
