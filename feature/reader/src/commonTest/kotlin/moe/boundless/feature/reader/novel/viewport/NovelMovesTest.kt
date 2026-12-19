package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The scrubber and the jump to a page: a place in the chapter, handed to the renderer as a landing. */
class NovelMovesTest {
    @Test
    fun `a scrubber move lands at that share of the characters`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.1)

            send(ReaderEvent.ScrubTo(0.6))

            val landing = assertNotNull(text.landing)
            assertEquals(0.6, landing.fraction)
            assertNull(landing.page)
            assertEquals("c2", landing.chapterId)
            assertEquals(18, ProseDocument(paragraphs).anchorAt(0.6).paragraph)
        }

    @Test
    fun `a scrubber move is held to zero to one and a number that is not one is dropped`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.1)

            send(ReaderEvent.ScrubTo(1.7))
            assertEquals(1.0, assertNotNull(text.landing).fraction)

            send(ReaderEvent.ScrubTo(-0.4))
            assertEquals(0.0, assertNotNull(text.landing).fraction)

            land()
            send(ReaderEvent.ScrubTo(Double.NaN))
            assertNull(text.landing)
        }

    @Test
    fun `every scrubber move is a fresh landing and counts as activity`() =
        runNovelTest {
            start()
            val chrome = CountingChrome(host.chrome)
            host.chrome = chrome

            send(ReaderEvent.ScrubTo(0.2))
            val first = assertNotNull(text.landing)
            send(ReaderEvent.ScrubTo(0.3))
            val second = assertNotNull(text.landing)

            assertNotEquals(first.id, second.id)
            assertEquals(0.3, second.fraction)
            assertEquals(2, chrome.activity)
        }

    @Test
    fun `a paged novel scrubs to a share too and the renderer finds the page`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 10)

            send(ReaderEvent.ScrubTo(0.5))

            val landing = assertNotNull(text.landing)
            assertEquals(0.5, landing.fraction)
            assertNull(landing.page)
        }

    @Test
    fun `a jump to a page of a paged novel lands on that page`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 10)

            send(ReaderEvent.JumpToPage(6))

            val landing = assertNotNull(text.landing)
            assertEquals(6, landing.page)
            assertNull(landing.fraction)
        }

    @Test
    fun `a jump is held inside the pages the renderer reported`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 10)

            send(ReaderEvent.JumpToPage(99))
            assertEquals(9, assertNotNull(text.landing).page)

            send(ReaderEvent.JumpToPage(-3))
            assertEquals(0, assertNotNull(text.landing).page)
        }

    @Test
    fun `a jump closes the dialog it came from`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 10)
            host.update { it.copy(sheet = ReaderSheet.JumpToPage(pageCount = 10, current = 0)) }

            send(ReaderEvent.JumpToPage(4))

            assertNull(state.sheet)
            assertEquals(4, assertNotNull(text.landing).page)
        }

    @Test
    fun `a scrolling novel has no page to jump to`() =
        runNovelTest {
            start()
            scrolled(fraction = 0.3)

            send(ReaderEvent.JumpToPage(4))

            assertNull(text.landing)
        }

    @Test
    fun `a jump waits for the renderer to report the pages`() =
        runNovelTest(novel = PagedNovel) {
            start()

            send(ReaderEvent.JumpToPage(4))

            assertNull(text.landing)
        }

    @Test
    fun `a landing the renderer placed is gone and does not come back with the next scrub`() =
        runNovelTest {
            start()
            send(ReaderEvent.ScrubTo(0.4))
            land()
            assertNull(text.landing)

            scrolled(fraction = 0.4)

            assertNull(text.landing)
        }
}
