package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.common.AppError
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `ToggleBookmark`: a bookmark at the top of the page, found again by its text, and taken away by a second press. */
class BookmarkTest {
    @Test
    fun `a bookmark is added at the top of the page`() =
        runMarksTest {
            start()
            scrolled(0.5)
            val top = placeAt(0.5)

            send(ReaderEvent.ToggleBookmark)

            val bookmark = saved.single()
            assertEquals(MarkKind.Bookmark, bookmark.kind)
            assertEquals(top.paragraph, bookmark.paragraph)
            assertEquals(MarkAnchors.bookmarkExcerpt(paragraphs[top.paragraph], top.offset), bookmark.quote)
            assertEquals(ProseDocument(paragraphs).fractionOf(top), bookmark.progress)
            assertEquals("c2", bookmark.chapterId)
            assertEquals("", bookmark.note)
        }

    @Test
    fun `adding a bookmark says so in a toast`() =
        runMarksTest {
            start()
            scrolled(0.5)

            send(ReaderEvent.ToggleBookmark)

            assertEquals("Bookmark added", state.toast?.text)
        }

    @Test
    fun `a second press at the same place removes the bookmark`() =
        runMarksTest {
            start()
            scrolled(0.5)
            send(ReaderEvent.ToggleBookmark)
            assertEquals(1, saved.size)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(emptyList(), saved)
            assertEquals("Bookmark removed", state.toast?.text)
        }

    @Test
    fun `a press on another page adds another bookmark and a press on the first removes only it`() =
        runMarksTest {
            start()
            scrolled(0.2)
            send(ReaderEvent.ToggleBookmark)
            scrolled(0.7)
            send(ReaderEvent.ToggleBookmark)
            assertEquals(2, saved.size)

            scrolled(0.2)
            send(ReaderEvent.ToggleBookmark)

            val left = saved.single()
            assertEquals(placeAt(0.7).paragraph, left.paragraph)
        }

    @Test
    fun `a paged novel is bookmarked at the top of its page`() =
        runMarksTest(novel = NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr)) {
            start()
            paged(page = 2, pageCount = 4, fraction = 0.5)
            val top = placeAt(0.5)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(top.paragraph, saved.single().paragraph)
            assertEquals(MarkAnchors.bookmarkExcerpt(paragraphs[top.paragraph], top.offset), saved.single().quote)
        }

    @Test
    fun `text that fits one screen is bookmarked at its start`() =
        runMarksTest {
            start()
            fits()

            send(ReaderEvent.ToggleBookmark)

            val bookmark = saved.single()
            assertEquals(0, bookmark.paragraph)
            assertEquals(MarkAnchors.bookmarkExcerpt(paragraphs[0], 0), bookmark.quote)
            assertEquals(0.0, bookmark.progress)
        }

    @Test
    fun `before anything was reported the top of the text is bookmarked`() =
        runMarksTest {
            start()

            send(ReaderEvent.ToggleBookmark)

            assertEquals(0, saved.single().paragraph)
        }

    @Test
    fun `a bookmark is in the text of the chapter for the page to draw`() =
        runMarksTest {
            start()
            scrolled(0.5)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(listOf(MarkKind.Bookmark), text.marks.map { it.kind })
        }

    @Test
    fun `a bookmark whose saved paragraph number is stale is still the one at its text`() =
        runMarksTest {
            start()
            scrolled(0.5)
            val top = placeAt(0.5)
            val excerpt = MarkAnchors.bookmarkExcerpt(paragraphs[top.paragraph], top.offset)
            seed(excerpt, kind = MarkKind.Bookmark, paragraph = (top.paragraph + 5) % paragraphs.size)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(emptyList(), saved)
        }

    @Test
    fun `a bookmark of another chapter at the same words does not count`() =
        runMarksTest {
            start()
            scrolled(0.5)
            val top = placeAt(0.5)
            seed(MarkAnchors.bookmarkExcerpt(paragraphs[top.paragraph], top.offset), chapter = "c3", kind = MarkKind.Bookmark)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(2, saved.size)
        }

    @Test
    fun `a highlight at the top of the page is not a bookmark there`() =
        runMarksTest {
            start()
            scrolled(0.5)
            val top = placeAt(0.5)
            seed(MarkAnchors.bookmarkExcerpt(paragraphs[top.paragraph], top.offset), paragraph = top.paragraph)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(listOf(MarkKind.Highlight, MarkKind.Bookmark), saved.map { it.kind })
        }

    @Test
    fun `a bookmark is made while history is paused`() =
        runMarksTest {
            fixture.incognito.set(true)
            start()
            scrolled(0.5)

            send(ReaderEvent.ToggleBookmark)

            assertEquals(1, saved.size)
        }

    @Test
    fun `a refused bookmark is a message in the store's own words and no toast`() =
        runMarksTest {
            start()
            scrolled(0.5)
            store.failWith = AppError.Storage("The device could not save that.")

            send(ReaderEvent.ToggleBookmark)

            assertEquals(emptyList(), saved)
            assertEquals("The device could not save that.", assertNotNull(state.message).text)
            assertNull(state.toast)
        }

    @Test
    fun `a refused removal keeps the bookmark and says so`() =
        runMarksTest {
            start()
            scrolled(0.5)
            send(ReaderEvent.ToggleBookmark)
            store.failWith = AppError.Storage("The device could not save that.")

            send(ReaderEvent.ToggleBookmark)

            assertEquals(1, saved.size)
            assertEquals("The device could not save that.", assertNotNull(state.message).text)
        }

    @Test
    fun `a title that holds as many marks as it can does not take a bookmark`() =
        runMarksTest {
            for (i in 0 until NovelMark.MAX_PER_TITLE) seed("filler $i", chapter = "c4")
            start()
            scrolled(0.5)

            send(ReaderEvent.ToggleBookmark)

            assertTrue(assertNotNull(state.message).isError)
            assertEquals(NovelMark.MAX_PER_TITLE, saved.size)
        }
}
