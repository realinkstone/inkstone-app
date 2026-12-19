package moe.boundless.feature.reader.session

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.session.chapters.novelText
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where a chapter loaded by a step, a jump or a reload lands, through the real holder and controllers. */
class SessionControllerLandingTest {
    private val paged = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr))

    @Test
    fun `the chapter reached by a step lands where the history left it`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c3", progress = 0.5))
            start()
            send(ReaderEvent.NextChapter)
            settle()

            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals("c3", landing.chapterId)
            assertEquals(2, landing.page)
            assertNull(landing.fraction)
        }

    @Test
    fun `a jump lands a paged comic on the cell its share stands for`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c4", progress = 0.5))
            start()
            onLane { steps.open("c4", null) }

            assertEquals("c4", chapterId)
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals("c4", landing.chapterId)
            assertEquals(2, landing.page)
            assertNull(landing.fraction)
        }

    @Test
    fun `a strip lands on the share itself and a chapter never opened lands nowhere`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c3", progress = 0.5))
            start()
            send(ReaderEvent.NextChapter)
            settle()
            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertNull(landing.page)
            assertEquals(0.5, landing.fraction)

            send(ReaderEvent.NextChapter)
            settle()
            assertNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
        }

    @Test
    fun `a chapter read to its end starts again from the top`() =
        runSessionTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c3", progress = 0.99))
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
        }

    @Test
    fun `every landing gets a fresh id`() =
        runSessionTest {
            fixture.history.seed(
                testHistoryRecord(MANGA, SRC, "c2", progress = 0.4),
                testHistoryRecord(MANGA, SRC, "c3", progress = 0.5, at = 2_000L),
            )
            start()
            val first = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            send(ReaderEvent.NextChapter)
            settle()
            val second = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)

            assertNotEquals(first.id, second.id)
        }

    @Test
    fun `backing into a novel by a gesture lands at its end and by a button at its top`() =
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            opened = ChapterRef(SERIES, "c3"),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            start()
            onLane { steps.step(forward = false, cause = StepCause.Pull) }
            val byPull = assertNotNull(assertIs<ReaderBody.Novel>(state.body).text.landing)
            assertEquals("c2", byPull.chapterId)
            assertEquals(1.0, byPull.fraction)

            onLane { steps.step(forward = false, cause = StepCause.Button) }
            assertEquals("c1", chapterId)
            assertNull(assertIs<ReaderBody.Novel>(state.body).text.landing)
        }

    @Test
    fun `a comic backs into the top of the chapter before whatever asked`() =
        runSessionTest {
            start()
            onLane { steps.step(forward = false, cause = StepCause.Pull) }

            assertEquals("c1", chapterId)
            assertNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
        }

    @Test
    fun `a jump opens the chapter named and claims nothing about the ones it skips`() =
        runSessionTest {
            start()
            onLane { steps.open("c5", null) }

            assertEquals("c5", chapterId)
            assertTrue(fixture.readMarks.calls.isEmpty())
            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a jump to the chapter right after the one on screen finishes it`() =
        runSessionTest {
            start()
            onLane { steps.open("c3", null) }

            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `a page picked from the grid lands on that page and claims nothing`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } },
        ) {
            start()
            onLane { steps.open("c3", 3) }

            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(3, landing.page)
            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a page past the end of the chapter is held to its last`() =
        runSessionTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } }) {
            start()
            onLane { steps.open("c4", 40) }

            assertEquals(3, assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing).page)
        }

    @Test
    fun `a page of the chapter already on screen is shown in place without loading it again`() =
        runSessionTest {
            start()
            onLane { steps.open("c2", 1) }

            val request = assertNotNull(state.command)
            assertEquals(ReaderCommand.ShowPage("c2", 1), request.command)
            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }

    @Test
    fun `a page past the end of the chapter on screen is shown at its last`() =
        runSessionTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } }) {
            start()
            onLane { steps.open("c2", 40) }

            assertEquals(ReaderCommand.ShowPage("c2", 3), assertNotNull(state.command).command)
        }

    @Test
    fun `a page before the start of the chapter on screen is shown at its first`() =
        runSessionTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(4)) } }) {
            start()
            onLane { steps.open("c2", -3) }

            assertEquals(ReaderCommand.ShowPage("c2", 0), assertNotNull(state.command).command)
        }

    @Test
    fun `a jump to a chapter the list does not have does nothing`() =
        runSessionTest {
            start()
            onLane { steps.open("nope", null) }

            assertEquals("c2", chapterId)
            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }

    @Test
    fun `a jump from the chapter on screen with no page does nothing`() =
        runSessionTest {
            start()
            onLane { steps.open("c2", null) }

            assertEquals(listOf("m1/c2"), client.pagesCalls)
            assertNull(state.command)
        }

    @Test
    fun `a page picked from the grid of a strip lands on that page`() =
        runSessionTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(6)) } }) {
            start()
            onLane { steps.open("c4", 2) }

            val landing = assertNotNull(assertIs<ReaderBody.Comic>(state.body).book.landing)
            assertEquals(2, landing.page)
            assertNull(landing.fraction)
        }

    @Test
    fun `a page picked for a novel opens the chapter at its top`() =
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            start()
            onLane { steps.open("c4", 2) }

            assertEquals("c4", chapterId)
            assertNull(assertIs<ReaderBody.Novel>(state.body).text.landing)
        }
}
