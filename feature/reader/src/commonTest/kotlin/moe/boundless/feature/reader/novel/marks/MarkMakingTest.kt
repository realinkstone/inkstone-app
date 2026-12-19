package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.common.AppError
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Highlight and Note: the held selection becomes a mark in the look the settings name. */
class MarkMakingTest {
    @Test
    fun `a highlight keeps the quote the text before it and the paragraph`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)

            send(ReaderEvent.AddHighlight)

            val mark = saved.single()
            assertEquals("paragraph number 3", mark.quote)
            assertEquals("Tale of c2, ", mark.prefix)
            assertEquals(0, mark.occurrence)
            assertEquals(3, mark.paragraph)
            assertEquals("c2", mark.chapterId)
            assertEquals(MarkKind.Highlight, mark.kind)
            assertEquals("", mark.note)
        }

    @Test
    fun `a highlight is in the text of the chapter after it is made`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)

            send(ReaderEvent.AddHighlight)

            assertEquals(saved, text.marks)
            assertTrue(MarkAnchors.place(paragraphs, text.marks).single().isLocated)
        }

    @Test
    fun `a highlight is made in a paged novel the same way`() =
        runMarksTest(novel = NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr)) {
            start()
            paged(page = 1, pageCount = 4, fraction = 0.3)
            select("paragraph number 6", inParagraph = 6)

            send(ReaderEvent.AddHighlight)

            assertEquals("paragraph number 6", saved.single().quote)
            assertEquals(saved, text.marks)
        }

    @Test
    fun `a highlight takes its colour and style from the novel settings`() =
        runMarksTest(novel = NovelReaderSettings(markColor = MarkColor.Blue, markStyle = MarkStyle.WavyUnderline)) {
            start()
            laidOut()
            select("word3", inParagraph = 1)

            send(ReaderEvent.AddHighlight)

            assertEquals(MarkColor.Blue, saved.single().color)
            assertEquals(MarkStyle.WavyUnderline, saved.single().style)
        }

    @Test
    fun `a look chosen in the settings after the reader opened is the look used`() =
        runMarksTest {
            start()
            laidOut()
            fixture.preferences.update { it.copy(novels = it.novels.copy(markColor = MarkColor.Pink, markStyle = MarkStyle.Underline)) }
            settle()
            select("word3", inParagraph = 1)

            send(ReaderEvent.AddHighlight)

            assertEquals(MarkColor.Pink, saved.single().color)
            assertEquals(MarkStyle.Underline, saved.single().style)
        }

    @Test
    fun `a highlight records how far through the chapter it is by characters`() =
        runMarksTest {
            start()
            laidOut()
            val (paragraph, start, end) = find("paragraph number 6", inParagraph = 6)
            send(ReaderEvent.Selection(paragraph, start, end))

            send(ReaderEvent.AddHighlight)

            val expected = ProseDocument(paragraphs).fractionOf(ProseAnchor(6, start))
            assertEquals(expected, saved.single().progress)
            assertTrue(saved.single().progress in 0.0..1.0)
        }

    @Test
    fun `a phrase said twice in a paragraph is told apart by its occurrence`() =
        runMarksTest(
            texts =
                mutableMapOf(
                    "c2" to listOf("He said no and she said no again, and then he said no. The rain fell.", "A second paragraph."),
                ),
        ) {
            start()
            laidOut()
            select("said no", occurrence = 2)

            send(ReaderEvent.AddHighlight)

            val mark = saved.single()
            assertEquals("said no", mark.quote)
            assertEquals(2, mark.occurrence)
            val span = MarkAnchors.place(paragraphs, text.marks).single().span
            assertEquals(paragraphs[0].lastIndexOf("said no"), assertNotNull(span).start)
        }

    @Test
    fun `a selection of only spaces makes no mark`() =
        runMarksTest {
            start()
            laidOut()
            val (paragraph, _, _) = find("paragraph number 2", inParagraph = 2)
            val space = paragraphs[paragraph].indexOf(' ')
            send(ReaderEvent.Selection(paragraph, space, space + 1))

            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
        }

    @Test
    fun `a selection with trailing spaces is trimmed to its words`() =
        runMarksTest {
            start()
            laidOut()
            val (paragraph, start, end) = find("word3", inParagraph = 2)
            send(ReaderEvent.Selection(paragraph, start - 1, end + 1))

            send(ReaderEvent.AddHighlight)

            assertEquals("word3", saved.single().quote)
        }

    @Test
    fun `with nothing selected a highlight makes no mark`() =
        runMarksTest {
            start()
            laidOut()

            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
            assertNull(state.message)
        }

    @Test
    fun `a selection is used once`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)
            send(ReaderEvent.AddHighlight)

            send(ReaderEvent.AddHighlight)

            assertEquals(1, saved.size)
        }

    @Test
    fun `a selection that is cleared makes no mark`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)
            send(ReaderEvent.Selection(paragraph = -1, start = 0, end = 0))

            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
        }

    @Test
    fun `a selection made in a chapter that is left makes no mark`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)
            send(ReaderEvent.NextChapter)
            laidOut()

            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
        }

    @Test
    fun `a selection made before the text was laid out again makes no mark`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)
            fixture.preferences.update { it.copy(novels = it.novels.copy(firstLineIndent = true)) }
            settle()

            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
        }

    @Test
    fun `a note is saved with the selection and makes it a note`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 1", inParagraph = 1)

            send(ReaderEvent.AddNote("check this later"))

            val mark = saved.single()
            assertEquals(MarkKind.Note, mark.kind)
            assertEquals("check this later", mark.note)
            assertEquals("paragraph number 1", mark.quote)
        }

    @Test
    fun `a note is trimmed`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 1", inParagraph = 1)

            send(ReaderEvent.AddNote("  spaced out \n"))

            assertEquals("spaced out", saved.single().note)
        }

    @Test
    fun `a blank note makes no mark and the selection is dismissed`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 1", inParagraph = 1)

            send(ReaderEvent.AddNote("   "))
            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
        }

    @Test
    fun `a note longer than the limit is cut by the store`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 1", inParagraph = 1)

            send(ReaderEvent.AddNote("n".repeat(NovelMark.NOTE_MAX + 100)))

            assertEquals(NovelMark.NOTE_MAX, saved.single().note.length)
        }

    @Test
    fun `marks are made while history is paused`() =
        runMarksTest {
            fixture.incognito.set(true)
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)

            send(ReaderEvent.AddHighlight)

            assertEquals(1, saved.size)
            assertNull(state.message)
        }

    @Test
    fun `a title that holds as many marks as it can says so and keeps what it has`() =
        runMarksTest {
            for (i in 0 until NovelMark.MAX_PER_TITLE) seed("filler $i", chapter = "c4")
            start()
            laidOut()
            select("paragraph number 3", inParagraph = 3)

            send(ReaderEvent.AddHighlight)

            assertEquals(NovelMark.MAX_PER_TITLE, saved.size)
            val message = assertNotNull(state.message)
            assertTrue(message.isError)
            assertEquals("This title has as many notes and highlights as it can keep.", message.text)
        }

    @Test
    fun `a refused write is a message in the store's own words`() =
        runMarksTest {
            start()
            laidOut()
            store.failWith = AppError.Storage("The device could not save that.")
            select("paragraph number 3", inParagraph = 3)

            send(ReaderEvent.AddHighlight)

            assertEquals(emptyList(), saved)
            assertEquals("The device could not save that.", assertNotNull(state.message).text)
        }

    @Test
    fun `a message is shown once and then cleared`() =
        runMarksTest {
            start()
            laidOut()
            store.failWith = AppError.Storage("The device could not save that.")
            select("paragraph number 3", inParagraph = 3)
            send(ReaderEvent.AddHighlight)

            acknowledgeMessage()

            assertNull(state.message)
        }
}
