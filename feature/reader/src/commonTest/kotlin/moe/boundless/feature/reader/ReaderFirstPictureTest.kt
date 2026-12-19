package moe.boundless.feature.reader

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The `screen.reader.load` span is the time to the first picture on screen, so the budget of 800 ms can see decoding and layout
 * (design 6.1): a body being published says nothing about either.
 */
class ReaderFirstPictureTest {
    private val begin = "begin screen.reader.load"
    private val end = "end screen.reader.load"

    private fun decoded(page: Int = 0) = ReaderEvent.PageDecoded("c2", page, 0.7)

    private fun viewport() = ReaderEvent.NovelViewport(paragraph = 0, offset = 0, fraction = 0.0, page = 0, pageCount = 3)

    @Test
    fun `the span stays open after the pages are known and ends when the first page has decoded`() =
        runReaderTest {
            settle()
            assertEquals(listOf(begin), tracer.events)

            send(decoded())
            settle()
            assertEquals(listOf(begin, end), tracer.events)
        }

    @Test
    fun `a second page decoding does not end the span again`() =
        runReaderTest {
            settle()
            send(decoded(0))
            send(decoded(1))
            settle()

            assertEquals(listOf(begin, end), tracer.events)
        }

    @Test
    fun `a comic viewport report is layout and does not end the span`() =
        runReaderTest {
            settle()
            send(ReaderEvent.ComicViewport(chapterId = "c2", page = 0, cell = 0, cellCount = 0, extent = 4000.0))
            settle()

            assertEquals(listOf(begin), tracer.events)
        }

    @Test
    fun `a novel ends the span at its first viewport report after the pagination reached the place`() =
        runReaderTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, "One.\n\nTwo.")) } },
        ) {
            settle()
            assertEquals(listOf(begin), tracer.events)

            send(viewport())
            settle()
            assertEquals(listOf(begin, end), tracer.events)
        }

    @Test
    fun `a body with nothing to draw ends the span at once`() {
        runReaderTest(configure = { pagesHandler = { _, _, _ -> Outcome.Failure(FAILURE) } }) {
            settle()
            assertEquals(listOf(begin, end), tracer.events)
        }
        runReaderTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, null)) } }) {
            settle()
            assertEquals(listOf(begin, end), tracer.events)
        }
        runReaderTest(
            chapters = listOf(testChapter("c1", "Chapter 1", 1.0), testChapter("c2", "Chapter 2 (Locked, unlocks in 5h 3m)", 2.0)),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, null)) } },
        ) {
            settle()
            assertEquals(listOf(begin, end), tracer.events)
        }
    }

    @Test
    fun `a title that fails to open ends the span`() =
        runReaderTest(configure = { detailsHandler = { Outcome.Failure(FAILURE) } }) {
            settle()

            assertEquals(listOf(begin, end), tracer.events)
        }

    @Test
    fun `a reader that is left before any picture closes the span`() =
        runReaderTest {
            settle()
            close()

            assertEquals(listOf(begin, end), tracer.events)
        }
}
