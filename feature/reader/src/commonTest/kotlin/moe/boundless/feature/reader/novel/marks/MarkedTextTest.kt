package moe.boundless.feature.reader.novel.marks

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.data.reader.NovelMarkChange
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.runReaderTest
import moe.boundless.feature.reader.session.StepCause
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** `NovelText.marks`: the marks of the chapter on screen, kept true to the store without the renderer asking. */
class MarkedTextTest {
    @Test
    fun `a mark of the open chapter is in the text once it has been laid out`() =
        runMarksTest {
            val mark = seed("paragraph number 2", paragraph = 2)
            start()

            laidOut()

            assertEquals(listOf(mark), text.marks)
        }

    @Test
    fun `marks that were read before the text arrived are put in when it is laid out`() =
        runMarksTest {
            val mark = seed("paragraph number 2", paragraph = 2)
            val gate = CompletableDeferred<Unit>()
            gates["c2"] = gate
            start()
            assertTrue(state.body is ReaderBody.Loading)

            gate.complete(Unit)
            settle()
            laidOut()

            assertEquals(listOf(mark), text.marks)
        }

    @Test
    fun `a mark of another chapter or another title is not in the text`() =
        runMarksTest {
            seed("paragraph number 2", chapter = "c3")
            seed("paragraph number 3", series = SERIES.copy(mangaId = "another"))
            start()

            laidOut()

            assertEquals(emptyList(), text.marks)
        }

    @Test
    fun `a mark whose text is gone stays in the text and is not placed`() =
        runMarksTest {
            val lost = seed("this sentence is not in the chapter")
            start()

            laidOut()

            assertEquals(listOf(lost), text.marks)
            assertFalse(MarkAnchors.place(paragraphs, text.marks).single().isLocated)
            assertEquals(listOf(lost), saved)
        }

    @Test
    fun `a bookmark is in the text beside the highlights`() =
        runMarksTest {
            val bookmark = seed("Tale of c2, paragraph number 4.", kind = MarkKind.Bookmark, paragraph = 4)
            val highlight = seed("paragraph number 2", paragraph = 2)
            start()

            laidOut()

            assertEquals(setOf(bookmark.id, highlight.id), text.marks.map { it.id }.toSet())
        }

    @Test
    fun `a mark added elsewhere appears at once and goes when it is removed`() =
        runMarksTest {
            start()
            laidOut()
            assertEquals(emptyList(), text.marks)

            val added = seed("paragraph number 4", paragraph = 4)
            settle()
            assertEquals(listOf(added), text.marks)

            store.remove(added.id)
            settle()
            assertEquals(emptyList(), text.marks)
        }

    @Test
    fun `a mark edited elsewhere changes in the text`() =
        runMarksTest {
            val mark = seed("paragraph number 4", paragraph = 4)
            start()
            laidOut()

            store.edit(mark.id, NovelMarkChange(note = "a thought"))
            settle()

            assertEquals(MarkKind.Note, text.marks.single().kind)
            assertEquals("a thought", text.marks.single().note)
        }

    @Test
    fun `stepping to another chapter swaps the marks for that chapter's once it has been laid out`() =
        runMarksTest {
            seed("paragraph number 2", chapter = "c2", paragraph = 2)
            val next = seed("paragraph number 5", chapter = "c3", paragraph = 5)
            start()
            laidOut()
            assertEquals(listOf("c2"), text.marks.map { it.chapterId })

            send(ReaderEvent.NextChapter)
            laidOut()

            assertEquals("c3", chapterId)
            assertEquals(listOf(next), text.marks)
        }

    @Test
    fun `a chapter opened through the host has its marks at once`() =
        runMarksTest {
            val far = seed("paragraph number 5", chapter = "c4", paragraph = 5)
            start()
            laidOut()

            host.steps.open("c4")
            settle()

            assertEquals("c4", chapterId)
            assertEquals(listOf(far), text.marks)
        }

    @Test
    fun `a chapter loaded again keeps its marks`() =
        runMarksTest {
            val mark = seed("paragraph number 2", paragraph = 2)
            start()
            laidOut()

            host.steps.reload()
            settle()

            assertTrue(state.body is ReaderBody.Novel)
            assertEquals(listOf(mark), text.marks)
        }

    @Test
    fun `reports after the first do not publish the marks again`() =
        runMarksTest {
            seed("paragraph number 2", paragraph = 2)
            start()
            laidOut()
            val placed = text.marks

            for (step in 1..20) scrolled(step / 25.0)

            assertSame(placed, text.marks)
        }

    @Test
    fun `a comic reader is left alone and its steps still reach the session`() {
        val holder = MarksHostHolder()
        runReaderTest(controllers = { host ->
            holder.host = host
            defaultControllers(host)
        }) {
            settle()
            assertTrue(state.body is ReaderBody.Comic)

            send(ReaderEvent.Selection(0, 0, 4))
            send(ReaderEvent.AddHighlight)
            settle()
            assertEquals(emptyList(), marks.marksOf(SERIES))

            holder.host.steps.step(forward = true, cause = StepCause.Button)
            settle()
            assertEquals("c3", state.chapter?.id)
        }
    }
}
