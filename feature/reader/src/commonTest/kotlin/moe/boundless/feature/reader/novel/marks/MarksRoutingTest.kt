package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.MarkColor
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.defaultControllers
import moe.boundless.feature.reader.runReaderTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Which events the marks controller answers and which it lets the controllers after it hear. */
class MarksRoutingTest {
    @Test
    fun `the events of the marks do not reach the controllers after it`() {
        val behind = MarksBehind()
        runMarksTest(behind = listOf(behind)) {
            val mark = seed("paragraph number 2", paragraph = 2)
            start()
            laidOut()
            behind.seen.clear()

            val events =
                listOf(
                    ReaderEvent.Selection(2, 0, 4),
                    ReaderEvent.AddHighlight,
                    ReaderEvent.AddNote("a note"),
                    ReaderEvent.EditMark(mark.id, color = MarkColor.Green),
                    ReaderEvent.RemoveMark("none"),
                    ReaderEvent.ToggleBookmark,
                    ReaderEvent.OpenMarks,
                    ReaderEvent.JumpToMark(mark.id),
                    ReaderEvent.ShareAsCard(mark.id),
                    ReaderEvent.AcceptSelectionOffer,
                    ReaderEvent.DeclineSelectionOffer,
                )
            for (event in events) send(event)

            assertEquals(emptyList(), behind.seen)
        }
    }

    @Test
    fun `the events every controller sees reach the ones after it`() {
        val behind = MarksBehind()
        runMarksTest(behind = listOf(behind)) {
            start()
            laidOut()
            behind.seen.clear()

            send(ReaderEvent.ScreenStopped)
            send(ReaderEvent.ScreenStarted)
            send(ReaderEvent.CloseSheet)

            assertEquals(listOf(ReaderEvent.ScreenStopped, ReaderEvent.ScreenStarted, ReaderEvent.CloseSheet), behind.seen)
        }
    }

    @Test
    fun `a comic reader answers none of them`() {
        val behind = MarksBehind()
        runReaderTest(controllers = { host -> defaultControllers(host) + behind }) {
            settle()
            behind.seen.clear()

            val events =
                listOf(
                    ReaderEvent.Selection(2, 0, 4),
                    ReaderEvent.AddHighlight,
                    ReaderEvent.ToggleBookmark,
                    ReaderEvent.OpenMarks,
                    ReaderEvent.JumpToMark("m"),
                    ReaderEvent.ShareAsCard(),
                    ReaderEvent.AcceptSelectionOffer,
                )
            for (event in events) send(event)
            settle()

            assertEquals(events, behind.seen)
            assertEquals(null, state.sheet)
            assertTrue(marks.marksOf(moe.boundless.feature.reader.SERIES).isEmpty())
        }
    }
}
