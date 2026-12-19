package moe.boundless.feature.reader.novel.marks

import moe.boundless.data.testing.scaledBudget
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.chaptersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** What the marks cost the reader in the shared code (design 15.1). */
class MarksBudgetTest {
    @Test
    fun `2000 reports over a text carrying 500 marks cost the holder 100 ms`() =
        runMarksTest {
            for (i in 0 until 500) seed("paragraph number ${i % 12}", paragraph = i % 12)
            start()
            laidOut()
            assertEquals(500, text.marks.size)

            val start = TimeSource.Monotonic.markNow()
            repeat(2000) { host.progress.moved("c2", 0.5, null) }
            val took = start.elapsedNow()

            assertTrue(took <= scaledBudget(100.milliseconds), "2000 reports took $took")
        }

    @Test
    fun `the marks sheet of a 2000 chapter title with 500 marks is built in 100 ms`() =
        runMarksTest(chapters = chaptersOf(2000)) {
            for (i in 0 until 500) seed("paragraph number ${i % 12}", chapter = "c${1 + i % 2000}")
            start()

            val start = TimeSource.Monotonic.markNow()
            send(ReaderEvent.OpenMarks)
            val took = start.elapsedNow()

            assertEquals(2000, assertNotNull(marksSheet).chapters.size)
            assertEquals(500, assertNotNull(marksSheet).marks.size)
            assertTrue(took <= scaledBudget(100.milliseconds), "the sheet took $took")
        }
}
