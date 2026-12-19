package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ChapterTransitions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Auto scroll of a scrolling novel: when it starts, how fast it runs, and everything that ends it. */
class NovelAutoScrollTest {
    private fun NovelRig.toggle() = send(ReaderEvent.ToggleAutoScroll)

    @Test
    fun `it starts at the speed of the setting and stops on the next press`() =
        runNovelTest(novel = NovelReaderSettings(autoScrollSpeed = 45.0)) {
            start()
            scrolled(fraction = 0.3)

            toggle()
            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 45.0), state.autoScroll)

            toggle()
            assertEquals(ReaderAutoScroll(), state.autoScroll)
        }

    @Test
    fun `nothing starts before the renderer has laid the chapter out`() =
        runNovelTest {
            start()

            toggle()

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `nothing starts for text that fits or is already at its end`() {
        runNovelTest {
            start()
            fits()
            toggle()
            assertFalse(state.autoScroll.playing)
        }
        runNovelTest {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            toggle()
            assertFalse(state.autoScroll.playing)
        }
    }

    @Test
    fun `a paged novel has no auto scroll`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 2, pageCount = 10)

            toggle()

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a new speed in the settings applies while it runs`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            changeNovels { it.copy(autoScrollSpeed = 80.0) }

            assertEquals(ReaderAutoScroll(playing = true, pointsPerSecond = 80.0), state.autoScroll)
        }

    @Test
    fun `reaching the end stops it and Buttons stays on the chapter`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            settle()

            assertFalse(state.autoScroll.playing)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `reaching the end in Auto Advance goes on to the next chapter`() =
        runNovelTest(navigation = ChapterNavigationSettings(mode = ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 0.3)
            toggle()

            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            settle()

            assertFalse(state.autoScroll.playing)
            assertEquals("c2", chapterId)
            assertNotNull(state.dwell)

            advance(ChapterTransitions.NOVEL_DWELL_MILLIS)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `reaching the end of the last chapter in Auto Advance finishes it`() =
        runNovelTest(
            navigation = ChapterNavigationSettings(mode = ChapterNavigationMode.AutoAdvance),
            opened = chapterRef("c5"),
        ) {
            start()
            scrolled(fraction = 0.3)
            toggle()

            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            settle()

            assertEquals("c5", chapterId)
            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
        }

    @Test
    fun `covering the screen pauses it and coming back runs it again`() {
        val spy = NovelBehind()
        runNovelTest(behind = listOf(spy)) {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.ScreenStopped)
            assertFalse(state.autoScroll.playing)

            send(ReaderEvent.ScreenStarted)
            assertTrue(state.autoScroll.playing)
            assertEquals(listOf(ReaderEvent.ScreenStopped, ReaderEvent.ScreenStarted), spy.seen)
        }
    }

    @Test
    fun `coming back does not start what was not running`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStarted)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `stopping it by hand before the screen is covered keeps it stopped on return`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()
            toggle()

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStarted)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `another chapter on screen ends it at the first report`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.NextChapter)
            settle()
            scrolled(fraction = 0.0)

            assertEquals("c3", chapterId)
            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `any event the reader hears after a chapter change ends it`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.TouchingPages(true))

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `switching to Paged ends it`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.ToggleNovelLayout)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `opening Find ends it`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.OpenFind)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `closing the reader ends it`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.Close)

            assertFalse(state.autoScroll.playing)
        }

    @Test
    fun `a finger on the pages is the renderer's business and is answered`() {
        val spy = NovelBehind()
        runNovelTest(behind = listOf(spy)) {
            start()
            scrolled(fraction = 0.3)
            toggle()

            send(ReaderEvent.TouchingPages(true))
            send(ReaderEvent.TouchingPages(false))

            assertTrue(state.autoScroll.playing)
            assertTrue(spy.seen.isEmpty())
        }
    }
}
