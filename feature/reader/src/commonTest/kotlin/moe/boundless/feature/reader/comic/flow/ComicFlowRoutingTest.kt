package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.comic.ComicFlowController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which events the comic flow answers, which it only watches, and that a novel never reaches it (design 17.9). */
class ComicFlowRoutingTest {
    private val ltr = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr)
    private val novelPages: suspend (String, String, Boolean) -> Outcome<ChapterContent> =
        { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, "He walked home.\n\nShe waited.")) }

    @Test
    fun `what the flow answers goes no further`() {
        val behind = Behind()
        runFlowTest(comic = ltr, behind = listOf(behind)) {
            start()
            behind.seen.clear()

            val answered =
                listOf(
                    ReaderEvent.ComicViewport("c2", page = 1, cell = 1, cellCount = 5),
                    ReaderEvent.PageDecoded("c2", page = 1, aspect = 0.7),
                    ReaderEvent.PullReleased(PullDirection.Next, 10.0),
                    ReaderEvent.PagedOverscroll(forward = true, distance = 10.0),
                )
            answered.forEach { send(it) }

            assertTrue(behind.seen.isEmpty(), "reached the next controller: ${behind.seen}")
        }
    }

    @Test
    fun `the screen events are seen by the flow and passed on`() {
        val behind = Behind()
        runFlowTest(behind = listOf(behind)) {
            start()
            behind.seen.clear()

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStarted)

            assertEquals(listOf(ReaderEvent.ScreenStopped, ReaderEvent.ScreenStarted), behind.seen)
        }
    }

    @Test
    fun `what belongs to the other controllers is not answered`() {
        runFlowTest {
            start()
            val flow = ComicFlowController(host)

            val others = listOf(ReaderEvent.OpenFind, ReaderEvent.FindStep(1), ReaderEvent.OpenMarks, ReaderEvent.OpenChapterSheet)

            // Asked directly: in the full chain the sheets answer some of these first, so the next controller would not see them.
            assertTrue(others.none { flow.handle(it) }, "the flow answered an event that is not its own")
        }
    }

    @Test
    fun `a novel never reaches the comic flow`() {
        val behind = Behind()
        runFlowTest(
            settings = ReaderSettings(novels = NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr)),
            details = testManga(MANGA, medium = SourceMedium.Novel),
            behind = listOf(behind),
            configure = { pagesHandler = novelPages },
        ) {
            start()
            behind.seen.clear()
            val events =
                listOf(
                    ReaderEvent.ComicViewport("c2", page = 0, cell = 0, cellCount = 0, extent = 0.0, offset = 0.0, lastPageDecoded = true),
                    ReaderEvent.PageDecoded("c2", page = 0, aspect = 0.7),
                    ReaderEvent.PullReleased(PullDirection.Next, 500.0),
                    ReaderEvent.PagedOverscroll(forward = true, distance = 500.0),
                )

            val flow = ComicFlowController(host)

            // Asked directly: the comic input answers some of these first when a comic is open, but never a novel's.
            assertTrue(events.none { flow.handle(it) }, "the comic flow answered a novel's event")
            assertEquals("c2", chapterId, "and no chapter was opened by it")
        }
    }
}
