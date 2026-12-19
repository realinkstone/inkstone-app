package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ProgressCadence
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.rules.ReaderKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** The viewport of a novel becoming progress, the history and the lookahead, through the real holder and session. */
class NovelViewportTest {
    @Test
    fun `a scrolling report becomes the character share of its place`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.4)

            assertEquals(0.4, state.progress.fraction, 1e-9)
            assertEquals(-1, state.progress.page)
            assertEquals(0, state.progress.pageCount)
        }

    @Test
    fun `a paged report carries the page and the page count and the character share`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 3, pageCount = 10, fraction = 0.35)

            assertEquals(ReaderProgress(fraction = 0.35, page = 3, pageCount = 10, cellCount = 0), state.progress)
        }

    @Test
    fun `the share is the one the document computes for the reported place`() =
        runNovelTest {
            start()
            val anchor = ProseDocument(paragraphs).anchorAt(0.6)
            val share = ProseDocument(paragraphs).fractionOf(anchor)
            send(ReaderEvent.NovelViewport(anchor.paragraph, anchor.offset, share, -1, 0, 900.0, 540.0))

            assertEquals(share, state.progress.fraction, 1e-9)
        }

    @Test
    fun `text that fits one screen reads as read`() =
        runNovelTest {
            start()
            fits()

            assertEquals(1.0, state.progress.fraction)
        }

    @Test
    fun `text that fits one page reads as read`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 1)

            assertEquals(1.0, state.progress.fraction)
            assertEquals(1, state.progress.pageCount)
        }

    @Test
    fun `longer text keeps its character share and does not read as read`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.25)
            assertEquals(0.25, state.progress.fraction, 1e-9)
        }

    @Test
    fun `a report that changes nothing leaves the state alone`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            val before = state.progress

            scrolled(fraction = 0.3)

            assertSame(before, state.progress)
        }

    @Test
    fun `a report names a place in the text or it is dropped`() =
        runNovelTest {
            start()
            send(ReaderEvent.NovelViewport(400, 0, 0.9, -1, 0, 900.0, 800.0))
            send(ReaderEvent.NovelViewport(-1, 0, 0.9, -1, 0, 900.0, 800.0))

            assertEquals(ReaderProgress(), state.progress)
        }

    @Test
    fun `a report with no text on screen is dropped`() =
        runNovelTest(paragraphs = emptyList()) {
            start()
            send(ReaderEvent.NovelViewport(0, 0, 0.5, -1, 0, 100.0, 50.0))

            assertEquals(ReaderProgress(), state.progress)
        }

    @Test
    fun `the first report of a novel is enough for the history to hold its place`() =
        runNovelTest {
            fixture.history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.4, isNovel = true))
            start()
            scrolled(fraction = 0.7)
            advance(ProgressCadence.WRITE_INTERVAL_MILLIS)

            assertEquals(
                0.7,
                fixture.history
                    .recordsFor(SERIES)
                    .single { it.chapterId == "c2" }
                    .progressFraction,
                1e-9,
            )
        }

    @Test
    fun `progress is written four seconds after the movement and not before`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.5)
            advance(ProgressCadence.WRITE_INTERVAL_MILLIS - 1)
            assertEquals(
                0.0,
                fixture.history
                    .recordsFor(SERIES)
                    .single { it.chapterId == "c2" }
                    .progressFraction,
                1e-9,
            )

            advance(1)
            assertEquals(
                0.5,
                fixture.history
                    .recordsFor(SERIES)
                    .single { it.chapterId == "c2" }
                    .progressFraction,
                1e-9,
            )
        }

    @Test
    fun `a text that fits one screen starts the lookahead of the next chapter`() =
        runNovelTest {
            start()
            val before = fixture.client.pagesCalls.size
            fits()

            assertEquals(before + 1, fixture.client.pagesCalls.size)
            assertEquals("m1/c3", fixture.client.pagesCalls.last())
        }

    @Test
    fun `a text that fits one page starts the lookahead of the next chapter`() =
        runNovelTest(novel = PagedNovel) {
            start()
            val before = fixture.client.pagesCalls.size
            paged(page = 0, pageCount = 1)

            assertEquals(before + 1, fixture.client.pagesCalls.size)
        }

    @Test
    fun `longer text does not look ahead at the start`() =
        runNovelTest {
            start()
            val before = fixture.client.pagesCalls.size
            scrolled(fraction = 0.1)

            assertEquals(before, fixture.client.pagesCalls.size)
        }

    @Test
    fun `a scrolling novel looks ahead at eighty percent once`() =
        runNovelTest {
            start()
            val before = fixture.client.pagesCalls.size
            scrolled(fraction = 0.79)
            assertEquals(before, fixture.client.pagesCalls.size)

            scrolled(fraction = 0.8)
            scrolled(fraction = 0.95)

            assertEquals(before + 1, fixture.client.pagesCalls.size)
        }

    @Test
    fun `a paged novel looks ahead two pages from the end`() =
        runNovelTest(novel = PagedNovel) {
            start()
            val before = fixture.client.pagesCalls.size
            paged(page = 7, pageCount = 10, fraction = 0.7)
            assertEquals(before, fixture.client.pagesCalls.size)

            paged(page = 8, pageCount = 10, fraction = 0.8)

            assertEquals(before + 1, fixture.client.pagesCalls.size)
        }

    @Test
    fun `the last chapter has no lookahead`() =
        runNovelTest(opened = ChapterRef(SERIES, "c5")) {
            start()
            val before = fixture.client.pagesCalls.size
            fits()

            assertEquals(before, fixture.client.pagesCalls.size)
        }

    @Test
    fun `switching preload next chapter off stops the lookahead`() =
        runNovelTest(navigation = ChapterNavigationSettings(preloadNextChapter = false)) {
            start()
            val before = fixture.client.pagesCalls.size
            fits()

            assertEquals(before, fixture.client.pagesCalls.size)
        }

    @Test
    fun `infinite scroll looks ahead whatever the preload setting says`() =
        runNovelTest(
            navigation = ChapterNavigationSettings(mode = ChapterNavigationMode.InfiniteScroll, preloadNextChapter = false),
        ) {
            start()
            val before = fixture.client.pagesCalls.size
            fits()

            assertEquals(before + 1, fixture.client.pagesCalls.size)
        }

    @Test
    fun `the lookahead of the next chapter is taken by the step`() =
        runNovelTest {
            start()
            fits()
            val calls = fixture.client.pagesCalls.size

            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c3", chapterId)
            assertEquals(calls, fixture.client.pagesCalls.size)
        }

    @Test
    fun `a report from the chapter left is not believed in the one entered`() =
        runNovelTest(paragraphs = storyParagraphs(30)) {
            start()
            scrolled(fraction = 0.9)
            send(ReaderEvent.NextChapter)
            settle()

            // Nothing was reported for c3 yet: a step waits for its renderer instead of using the old chapter's end.
            key(ReaderKey.PageDown)

            assertEquals("c3", chapterId)
            assertNull(command)
        }

    @Test
    fun `a report is kept with its chapter and the next chapter reports afresh`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.9)
            send(ReaderEvent.NextChapter)
            settle()
            scrolled(fraction = 0.2)

            assertEquals("c3", chapterId)
            assertEquals(0.2, state.progress.fraction, 1e-9)
        }
}
