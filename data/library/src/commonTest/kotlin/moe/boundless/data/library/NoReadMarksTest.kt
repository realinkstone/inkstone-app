package moe.boundless.data.library

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoReadMarksTest {
    @Test
    fun `nothing is read and there is nothing to continue`() =
        runTest {
            val state = NoReadMarks.observe(SeriesRef("s", "m")).first()

            assertTrue(state.readChapterIds.isEmpty())
            assertNull(state.resumeChapterId)
            assertNull(state.anchor)
        }

    @Test
    fun `every series reads the same empty state`() =
        runTest {
            assertEquals(NoReadMarks.observe(SeriesRef("a", "1")).first(), NoReadMarks.observe(SeriesRef("b", "2")).first())
        }

    @Test
    fun `a write changes nothing and reports nothing done`() =
        runTest {
            val series = SeriesRef("s", "m")

            assertEquals(Outcome.Success(0), NoReadMarks.markRead(series, listOf("c1")))
            assertEquals(Outcome.Success(0), NoReadMarks.markUnread(series, listOf("c1")))
            assertEquals(Outcome.Success(0), NoReadMarks.markAllUnread(listOf(series)))
            assertEquals(Outcome.Success(0), NoReadMarks.prune(series, setOf("c1")))
            assertTrue(
                NoReadMarks
                    .observe(series)
                    .first()
                    .readChapterIds
                    .isEmpty(),
            )
        }
}
