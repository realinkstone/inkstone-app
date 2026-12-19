package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ShareCardRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `ShareAsCard`: what the Share as Card editor starts from. The editor itself is the novel renderer's. */
class ShareCardTest {
    private val ReaderSheet?.card: ShareCardRequest
        get() = assertNotNull(this as? ReaderSheet.ShareCard, "the card editor is in front").request

    @Test
    fun `a highlight carries its quote its colour and its chapter's label`() =
        runMarksTest {
            val mark = seed("paragraph number 3", color = MarkColor.Blue, paragraph = 3)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.ShareAsCard(mark.id))

            val request = state.sheet.card
            assertEquals("paragraph number 3", request.quote)
            assertEquals(MarkColor.Blue, request.accent)
            assertEquals("Chapter 2", request.chapterLabel)
        }

    @Test
    fun `the card names the novel`() =
        runMarksTest {
            val mark = seed("paragraph number 3", paragraph = 3)
            start()
            laidOut()

            send(ReaderEvent.ShareAsCard(mark.id))

            val title = assertNotNull(state.title).title
            assertEquals(title, state.sheet.card.title)
            assertTrue(title.isNotEmpty())
        }

    @Test
    fun `a mark of another chapter carries that chapter's label`() =
        runMarksTest {
            val mark = seed("paragraph number 3", chapter = "c4", paragraph = 3)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.ShareAsCard(mark.id))

            assertEquals("Chapter 4", state.sheet.card.chapterLabel)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `a mark whose chapter the sheet does not list carries no chapter label`() =
        runMarksTest {
            val mark = seed("paragraph number 3", chapter = "gone", paragraph = 3)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.ShareAsCard(mark.id))

            assertEquals("", state.sheet.card.chapterLabel)
        }

    @Test
    fun `a selection carries the selected slice the chapter on screen and the reader's mark colour`() =
        runMarksTest(novel = NovelReaderSettings(markColor = MarkColor.Pink)) {
            start()
            laidOut()
            select("paragraph number 5", inParagraph = 5)

            send(ReaderEvent.ShareAsCard())

            val request = state.sheet.card
            assertEquals("paragraph number 5", request.quote)
            assertEquals("Chapter 2", request.chapterLabel)
            assertEquals(MarkColor.Pink, request.accent)
        }

    @Test
    fun `a selection is shared once`() =
        runMarksTest {
            start()
            laidOut()
            select("paragraph number 5", inParagraph = 5)
            send(ReaderEvent.ShareAsCard())
            host.update { it.copy(sheet = null) }

            send(ReaderEvent.ShareAsCard())

            assertNull(state.sheet)
        }

    @Test
    fun `a selection past the end of its paragraph is cut to it`() =
        runMarksTest {
            start()
            laidOut()
            val last = paragraphs[3].length
            send(ReaderEvent.Selection(3, last - 6, last + 50))

            send(ReaderEvent.ShareAsCard())

            assertEquals(paragraphs[3].substring(last - 6), state.sheet.card.quote)
        }

    @Test
    fun `a bookmark opens nothing`() =
        runMarksTest {
            val bookmark = seed("Tale of c2, paragraph number 3.", kind = MarkKind.Bookmark, paragraph = 3)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)
            val sheet = state.sheet

            send(ReaderEvent.ShareAsCard(bookmark.id))

            assertEquals(sheet, state.sheet)
        }

    @Test
    fun `a quote that is blank once cleaned opens nothing`() =
        runMarksTest {
            val blank = seed("  \n\t ", paragraph = 3)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)
            val sheet = state.sheet

            send(ReaderEvent.ShareAsCard(blank.id))

            assertEquals(sheet, state.sheet)
        }

    @Test
    fun `a selection of only spaces opens nothing`() =
        runMarksTest {
            start()
            laidOut()
            val space = paragraphs[2].indexOf(' ')
            send(ReaderEvent.Selection(2, space, space + 1))

            send(ReaderEvent.ShareAsCard())

            assertNull(state.sheet)
        }

    @Test
    fun `with no selection nothing opens`() =
        runMarksTest {
            start()
            laidOut()

            send(ReaderEvent.ShareAsCard())

            assertNull(state.sheet)
        }

    @Test
    fun `a mark that is not there opens nothing`() =
        runMarksTest {
            start()
            laidOut()

            send(ReaderEvent.ShareAsCard("no-such-mark"))

            assertNull(state.sheet)
        }

    @Test
    fun `a long quote is cut by the shared card rule`() =
        runMarksTest {
            val long = List(400) { "word$it" }.joinToString(" ")
            val mark = seed(long, paragraph = 3)
            start()
            laidOut()

            send(ReaderEvent.ShareAsCard(mark.id))

            val quote = state.sheet.card.quote
            assertEquals(ExcerptCard.quote(listOf(long)), quote)
            assertTrue(quote.endsWith("…"))
            assertTrue(quote.length <= ExcerptCard.MAX_CHARS + 1)
        }

    @Test
    fun `a quote with an indent and a line wrap is cleaned`() =
        runMarksTest {
            val mark = seed("  first words\n  and the rest ", paragraph = 3)
            start()
            laidOut()

            send(ReaderEvent.ShareAsCard(mark.id))

            assertEquals(ExcerptCard.quote(listOf("  first words\n  and the rest ")), state.sheet.card.quote)
        }

    @Test
    fun `the card takes the place of the marks sheet and the store is not followed any more`() =
        runMarksTest {
            val mark = seed("paragraph number 3", paragraph = 3)
            start()
            laidOut()
            send(ReaderEvent.OpenMarks)

            send(ReaderEvent.ShareAsCard(mark.id))
            seed("paragraph number 4", paragraph = 4)
            settle()

            assertTrue(state.sheet is ReaderSheet.ShareCard)
        }

    @Test
    fun `a card is shared while history is paused`() =
        runMarksTest {
            fixture.incognito.set(true)
            val mark = seed("paragraph number 3", paragraph = 3)
            start()
            laidOut()

            send(ReaderEvent.ShareAsCard(mark.id))

            assertTrue(state.sheet is ReaderSheet.ShareCard)
        }
}
