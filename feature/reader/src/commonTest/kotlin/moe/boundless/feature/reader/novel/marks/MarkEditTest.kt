package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.common.AppError
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ReaderEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `EditMark` and `RemoveMark`: a change goes to the store and a field left null is left alone. */
class MarkEditTest {
    @Test
    fun `editing only the colour keeps the note and the style`() =
        runMarksTest {
            val mark = seed("paragraph number 2", note = "keep me", color = MarkColor.Yellow, style = MarkStyle.Underline)
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, color = MarkColor.Green))

            val edited = saved.single()
            assertEquals(MarkColor.Green, edited.color)
            assertEquals("keep me", edited.note)
            assertEquals(MarkStyle.Underline, edited.style)
            assertEquals(MarkKind.Note, edited.kind)
        }

    @Test
    fun `editing only the style keeps the colour and the note`() =
        runMarksTest {
            val mark = seed("paragraph number 2", note = "keep me", color = MarkColor.Pink, style = MarkStyle.Highlighter)
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, style = MarkStyle.WavyUnderline))

            val edited = saved.single()
            assertEquals(MarkStyle.WavyUnderline, edited.style)
            assertEquals(MarkColor.Pink, edited.color)
            assertEquals("keep me", edited.note)
        }

    @Test
    fun `a note edit turns a highlight into a note`() =
        runMarksTest {
            val mark = seed("paragraph number 2", color = MarkColor.Blue, style = MarkStyle.Underline)
            start()
            laidOut()
            assertEquals(MarkKind.Highlight, saved.single().kind)

            send(ReaderEvent.EditMark(mark.id, note = "she lies here"))

            val edited = saved.single()
            assertEquals(MarkKind.Note, edited.kind)
            assertEquals("she lies here", edited.note)
            assertEquals(MarkColor.Blue, edited.color)
            assertEquals(MarkStyle.Underline, edited.style)
        }

    @Test
    fun `emptying a note turns a note back into a highlight`() =
        runMarksTest {
            val mark = seed("paragraph number 2", note = "to go")
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, note = ""))

            assertEquals(MarkKind.Highlight, saved.single().kind)
            assertEquals("", saved.single().note)
        }

    @Test
    fun `colour style and note change together`() =
        runMarksTest {
            val mark = seed("paragraph number 2")
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, note = "n", color = MarkColor.Orange, style = MarkStyle.WavyUnderline))

            val edited = saved.single()
            assertEquals(Triple(MarkColor.Orange, MarkStyle.WavyUnderline, "n"), Triple(edited.color, edited.style, edited.note))
        }

    @Test
    fun `an edit with nothing to change writes nothing`() =
        runMarksTest {
            val mark = seed("paragraph number 2")
            start()
            laidOut()
            val before = saved.single()

            send(ReaderEvent.EditMark(mark.id))

            assertEquals(before, saved.single())
        }

    @Test
    fun `naming a bookmark keeps it a bookmark and clearing the name too`() =
        runMarksTest {
            val bookmark = seed("Tale of c2, paragraph number 3.", kind = MarkKind.Bookmark, paragraph = 3)
            start()
            laidOut()

            send(ReaderEvent.EditMark(bookmark.id, note = "Before the duel"))
            assertEquals(MarkKind.Bookmark, saved.single().kind)
            assertEquals("Before the duel", saved.single().note)

            send(ReaderEvent.EditMark(bookmark.id, note = ""))
            assertEquals(MarkKind.Bookmark, saved.single().kind)
        }

    @Test
    fun `every edit moves the update time forward`() =
        runMarksTest {
            val mark = seed("paragraph number 2")
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, color = MarkColor.Green))
            val first = saved.single().updatedAtEpochMillis
            send(ReaderEvent.EditMark(mark.id, color = MarkColor.Pink))

            assertTrue(first > mark.updatedAtEpochMillis)
            assertTrue(saved.single().updatedAtEpochMillis > first)
        }

    @Test
    fun `an edit shows in the text of the chapter`() =
        runMarksTest {
            val mark = seed("paragraph number 2", paragraph = 2)
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, color = MarkColor.Green))

            assertEquals(MarkColor.Green, text.marks.single().color)
        }

    @Test
    fun `an edit of a mark that is not there changes nothing and says nothing`() =
        runMarksTest {
            seed("paragraph number 2")
            start()
            laidOut()
            val before = saved

            send(ReaderEvent.EditMark("no-such-mark", color = MarkColor.Green))

            assertEquals(before, saved)
            assertNull(state.message)
        }

    @Test
    fun `a refused edit is a message in the store's own words`() =
        runMarksTest {
            val mark = seed("paragraph number 2")
            start()
            laidOut()
            store.failWith = AppError.Storage("The device could not save that.")

            send(ReaderEvent.EditMark(mark.id, color = MarkColor.Green))

            assertEquals(MarkColor.Yellow, saved.single().color)
            val message = assertNotNull(state.message)
            assertTrue(message.isError)
            assertEquals("The device could not save that.", message.text)
        }

    @Test
    fun `removing a mark deletes it and takes it out of the text`() =
        runMarksTest {
            val keep = seed("paragraph number 4", paragraph = 4)
            val mark = seed("paragraph number 2", paragraph = 2)
            start()
            laidOut()
            assertEquals(2, text.marks.size)

            send(ReaderEvent.RemoveMark(mark.id))

            assertEquals(listOf(keep), saved)
            assertEquals(listOf(keep), text.marks)
        }

    @Test
    fun `removing a mark that is not there changes nothing and says nothing`() =
        runMarksTest {
            seed("paragraph number 2")
            start()
            laidOut()

            send(ReaderEvent.RemoveMark("no-such-mark"))

            assertEquals(1, saved.size)
            assertNull(state.message)
        }

    @Test
    fun `a refused removal keeps the mark and says so`() =
        runMarksTest {
            val mark = seed("paragraph number 2")
            start()
            laidOut()
            store.failWith = AppError.Storage("The device could not save that.")

            send(ReaderEvent.RemoveMark(mark.id))

            assertEquals(listOf<NovelMark>(mark), saved)
            assertEquals("The device could not save that.", assertNotNull(state.message).text)
        }

    @Test
    fun `editing and removing work while history is paused`() =
        runMarksTest {
            fixture.incognito.set(true)
            val mark = seed("paragraph number 2")
            start()
            laidOut()

            send(ReaderEvent.EditMark(mark.id, color = MarkColor.Green))
            assertEquals(MarkColor.Green, saved.single().color)
            send(ReaderEvent.RemoveMark(mark.id))

            assertEquals(emptyList(), saved)
        }
}
