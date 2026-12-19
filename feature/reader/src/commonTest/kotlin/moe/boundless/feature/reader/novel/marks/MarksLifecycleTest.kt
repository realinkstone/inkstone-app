package moe.boundless.feature.reader.novel.marks

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The marks controller stops following the store when the reader goes. */
class MarksLifecycleTest {
    @Test
    fun `after the reader closed the store is not followed`() =
        runMarksTest {
            start()
            laidOut()

            send(ReaderEvent.Close)
            seed("paragraph number 4", paragraph = 4)
            settle()
            send(ReaderEvent.ScreenStopped)

            assertEquals(emptyList(), text.marks)
        }

    @Test
    fun `after the reader closed an open marks sheet is not followed`() =
        runMarksTest {
            start()
            send(ReaderEvent.OpenMarks)
            val before = state.sheet

            send(ReaderEvent.Close)
            seed("paragraph number 4", paragraph = 4)
            settle()

            assertEquals(before, state.sheet)
            assertEquals(emptyList(), (state.sheet as ReaderSheet.Marks).marks)
        }

    @Test
    fun `the reader being cleared stops the store being followed`() =
        runMarksTest {
            start()
            laidOut()

            fixture.close()
            seed("paragraph number 4", paragraph = 4)
            fixture.runPending()

            assertNull(state.sheet)
            assertEquals(emptyList(), text.marks)
        }
}
