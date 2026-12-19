package moe.boundless.feature.reader.comic.input

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.comic.ComicInputController
import moe.boundless.feature.reader.rules.KeyPress
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which events the comic input answers and which it only watches or leaves to the controllers behind it (design 17.9). */
class ComicInputRoutingTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)

    @Test
    fun `what the comic input answers goes no further`() {
        val behind = Behind()
        runInputTest(ltr, device = MacDevice, behind = listOf(behind)) {
            start()
            paged(cell = 2, cellCount = 5)
            behind.seen.clear()

            val answered =
                listOf(
                    ReaderEvent.Tap(0.9, 0.5),
                    ReaderEvent.Key(KeyPress(ReaderKey.ArrowRight)),
                    ReaderEvent.StepPage(forward = true),
                    ReaderEvent.ScrubTo(0.5),
                    ReaderEvent.JumpToPage(1),
                    ReaderEvent.ToggleAutoScroll,
                    ReaderEvent.TouchingPages(true),
                    ReaderEvent.CycleReadingMode,
                    ReaderEvent.ToggleReadingDirection,
                )
            answered.forEach { send(it) }

            assertTrue(behind.seen.isEmpty(), "reached the next controller: ${behind.seen}")
        }
    }

    @Test
    fun `the screen events are seen and passed on and the viewport report is the flow's`() {
        val behind = Behind()
        runInputTest(ltr, behind = listOf(behind)) {
            start()
            behind.seen.clear()
            val report = ReaderEvent.ComicViewport("c2", page = 1, cell = 1, cellCount = 5)

            send(report)
            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStarted)

            // The comic flow answers the viewport report, so only the screen events pass on to the next controller.
            assertEquals(listOf(ReaderEvent.ScreenStopped, ReaderEvent.ScreenStarted), behind.seen)
        }
    }

    @Test
    fun `the sheets events are not the comic input's and the flow answers the pull and the decode`() {
        val behind = Behind()
        runInputTest(ltr, behind = listOf(behind)) {
            start()
            behind.seen.clear()
            val answeredByTheFlow =
                listOf(
                    ReaderEvent.PullReleased(PullDirection.Next, 120.0),
                    ReaderEvent.PagedOverscroll(forward = true, distance = 90.0),
                    ReaderEvent.PageDecoded("c2", 0, 0.7),
                )

            answeredByTheFlow.forEach { send(it) }

            assertTrue(behind.seen.isEmpty(), "the flow answers these, so they stop there: ${behind.seen}")
            // The sheets answer these two, so the comic input is asked directly.
            val comic = ComicInputController(host)
            assertFalse(comic.handle(ReaderEvent.OpenJumpToPage))
            assertFalse(comic.handle(ReaderEvent.OpenChapterSheet))
        }
    }

    @Test
    fun `a chapter that is not open for reading gives the comic input nothing to answer`() {
        val behind = Behind()
        runInputTest(ltr, behind = listOf(behind)) {
            // Before the title has opened the kind is not known.
            fixture.settle()
            host.update { it.copy(kind = null) }
            behind.seen.clear()

            send(ReaderEvent.Tap(0.9, 0.5))

            assertEquals(listOf<ReaderEvent>(ReaderEvent.Tap(0.9, 0.5)), behind.seen)
        }
    }
}
