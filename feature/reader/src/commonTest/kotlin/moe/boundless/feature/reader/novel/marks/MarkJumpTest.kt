package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.data.library.ReadState
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `JumpToMark`: the mark is found in the text again and the viewport lands on it, in this chapter or another. */
class MarkJumpTest {
    private fun MarksRig.landedAt(): ProseAnchor {
        val landing = assertNotNull(text.landing, "a landing was asked for")
        return ProseDocument(paragraphs).anchorAt(assertNotNull(landing.fraction))
    }

    @Test
    fun `a mark in this chapter lands on its text and closes the sheet`() =
        runMarksTest {
            val mark = seed("paragraph number 7", paragraph = 7)
            start()
            laidOut()
            land()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.JumpToMark(mark.id))

            val at = find("paragraph number 7", inParagraph = 7)
            assertEquals(ProseAnchor(at.first, at.second), landedAt())
            assertNull(state.sheet)
            assertEquals("c2", chapterId)
            assertNull(state.message)
        }

    @Test
    fun `a mark that moved to another paragraph is found by its text`() =
        runMarksTest {
            val mark = seed("paragraph number 7", paragraph = 1)
            start()
            laidOut()

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals(7, landedAt().paragraph)
        }

    @Test
    fun `a phrase said twice is told apart by its occurrence`() =
        runMarksTest(
            texts =
                mutableMapOf("c2" to listOf("He said no and she said no again, and then he said no. The rain fell.", "Another paragraph.")),
        ) {
            val mark = seed("said no", prefix = "and she ", occurrence = 1, paragraph = 0)
            start()
            laidOut()

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals(ProseAnchor(0, paragraphs[0].indexOf("said no", paragraphs[0].indexOf("said no") + 1)), landedAt())
        }

    @Test
    fun `a bookmark is found by its excerpt`() =
        runMarksTest {
            start()
            laidOut()
            val excerpt = MarkAnchors.bookmarkExcerpt(paragraphs[5], 0)
            val bookmark = seed(excerpt, kind = MarkKind.Bookmark, paragraph = 5)

            send(ReaderEvent.JumpToMark(bookmark.id))

            assertEquals(ProseAnchor(5, 0), landedAt())
        }

    @Test
    fun `a mark is found again after the text was laid out with a first line indent`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 6", inParagraph = 6)
            send(ReaderEvent.AddHighlight)
            val before = paragraphs
            fixture.preferences.update { it.copy(novels = it.novels.copy(firstLineIndent = true)) }
            settle()
            assertTrue(paragraphs != before, "the paragraphs carry the indent now")

            val placed = MarkAnchors.place(paragraphs, text.marks).single()
            send(ReaderEvent.JumpToMark(saved.single().id))

            val span = assertNotNull(placed.span)
            assertEquals("paragraph number 6", paragraphs[span.paragraph].substring(span.start, span.end))
            assertEquals(ProseAnchor(span.paragraph, span.start), landedAt())
        }

    @Test
    fun `a mark is found again after the chapter text changed`() =
        runMarksTest {
            val mark = seed("paragraph number 6", paragraph = 6)
            start()
            laidOut()
            texts["c2"] = listOf("A new opening paragraph the source added.") + storyParagraphs("c2")

            host.steps.reload()
            settle()
            laidOut()
            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals(7, landedAt().paragraph)
            assertEquals(listOf(mark), text.marks)
        }

    @Test
    fun `a mark in another chapter opens that chapter and lands on its text`() =
        runMarksTest {
            val mark = seed("paragraph number 9", chapter = "c4", paragraph = 9)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals("c4", chapterId)
            assertTrue(state.body is ReaderBody.Novel)
            assertEquals(9, landedAt().paragraph)
            assertNull(state.sheet)
            assertEquals(listOf(mark), text.marks)
            assertNull(state.message)
        }

    @Test
    fun `a jump needs no open sheet`() =
        runMarksTest {
            val mark = seed("paragraph number 3", paragraph = 3)
            start()
            laidOut()

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals(3, landedAt().paragraph)
        }

    @Test
    fun `a mark of a chapter the sheet does not list jumps nowhere`() =
        runMarksTest(navigation = ChapterNavigationSettings(skipReadChapters = true)) {
            fixture.readMarks.set(SERIES, ReadState(readChapterIds = setOf("c4")))
            val mark = seed("paragraph number 9", chapter = "c4", paragraph = 9)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)
            val sheet = state.sheet
            val landing = text.landing

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals("c2", chapterId)
            assertEquals(sheet, state.sheet)
            assertEquals(landing, text.landing)
            assertNull(state.message)
        }

    @Test
    fun `a mark whose text is gone says so once and moves nowhere`() =
        runMarksTest {
            val mark = seed("this sentence is not in the chapter", paragraph = 2)
            start()
            laidOut()
            land()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.JumpToMark(mark.id))

            val message = assertNotNull(state.message)
            assertEquals(MarkTexts.NOT_FOUND, message.text)
            assertTrue(!message.isError)
            assertNull(text.landing)
            assertNull(state.sheet)
            acknowledgeMessage()
            assertNull(state.message)
        }

    @Test
    fun `a mark of another chapter whose text is gone opens the chapter where it stood and says so once`() =
        runMarksTest {
            val mark = seed("this sentence is not in the chapter", chapter = "c4", progress = 0.4)
            start()
            laidOut()

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals("c4", chapterId)
            assertEquals(0.4, text.landing?.fraction)
            assertEquals(MarkTexts.NOT_FOUND, assertNotNull(state.message).text)
            acknowledgeMessage()
            assertNull(state.message)
        }

    @Test
    fun `a chapter that does not open leaves the sheet where it is`() =
        runMarksTest {
            val mark = seed("paragraph number 9", chapter = "c4", paragraph = 9)
            failing += "c4"
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.JumpToMark(mark.id))

            assertTrue(state.body is ReaderBody.Failed)
            assertNotNull(marksSheet)
            assertNull(state.message)
        }

    @Test
    fun `a mark that is not there is not a jump`() =
        runMarksTest {
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.JumpToMark("no-such-mark"))

            assertNotNull(marksSheet)
            assertNull(state.message)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `a jump while history is paused still lands`() =
        runMarksTest(opened = ChapterRef(SERIES, "c1")) {
            fixture.incognito.set(true)
            val mark = seed("paragraph number 4", chapter = "c1", paragraph = 4)
            start()
            laidOut()

            send(ReaderEvent.JumpToMark(mark.id))

            assertEquals(4, landedAt().paragraph)
        }

    private fun MarksRig.land() {
        text.landing?.let { send(ReaderEvent.LandingHandled(it.id)) }
    }
}
