package moe.boundless.kmp.reader.novel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import moe.boundless.core.model.reader.novel.ProseSlice
import moe.boundless.core.tracing.TraceNames
import moe.boundless.data.testing.RecordingTracer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NovelPaginatorTest {
    private val lineOf = ParagraphMeasurer { text, _ -> (text.indices step 8).map { LineMetric(it, minOf(it + 8, text.length), 10.0) } }
    private val chapter = listOf("aaaaaaaabbbbbbbb", "cccccccc", "dddddddd")

    private fun request(
        paragraphs: List<String> = chapter,
        measurer: ParagraphMeasurer = lineOf,
    ) = PaginationRequest(paragraphs, measurer, width = 80.0, height = 20.0, paragraphSpacing = 0.0)

    private class Rig(
        scope: TestScope,
    ) {
        val tracer = RecordingTracer()
        val delivered = mutableListOf<List<List<ProseSlice>>>()
        val paginator = NovelPaginator(scope, StandardTestDispatcher(scope.testScheduler), tracer)
    }

    @Test
    fun `a request paginates the chapter and delivers the pages on the scope`() =
        runTest {
            val rig = Rig(this)

            rig.paginator.request(request()) { rig.delivered += it }
            assertTrue(rig.paginator.busy)
            advanceUntilIdle()

            assertEquals(1, rig.delivered.size)
            assertEquals(2, rig.delivered.single().size)
            assertFalse(rig.paginator.busy)
        }

    @Test
    fun `the pass runs inside the paginate span`() =
        runTest {
            val rig = Rig(this)

            rig.paginator.request(request()) { rig.delivered += it }
            advanceUntilIdle()

            assertEquals(listOf("begin ${TraceNames.READER_PAGINATE}", "end ${TraceNames.READER_PAGINATE}"), rig.tracer.events)
            assertEquals("reader.novel.paginate", TraceNames.READER_PAGINATE)
        }

    @Test
    fun `a newer request cancels the one before it so only the newest is delivered`() =
        runTest {
            val rig = Rig(this)
            val second = listOf("eeeeeeee")

            rig.paginator.request(request()) { rig.delivered += it }
            rig.paginator.request(request(second)) { rig.delivered += it }
            advanceUntilIdle()

            assertEquals(1, rig.delivered.size)
            assertEquals(1, rig.delivered.single().size)
        }

    @Test
    fun `a pass cancelled between two paragraphs stops measuring`() =
        runTest {
            val rig = Rig(this)
            var measured = 0
            lateinit var paginator: NovelPaginator
            val cancelling =
                ParagraphMeasurer { text, width ->
                    measured++
                    if (measured == 2) paginator.cancel()
                    lineOf.lines(text, width)
                }
            paginator = rig.paginator

            paginator.request(request(measurer = cancelling)) { rig.delivered += it }
            advanceUntilIdle()

            assertEquals(2, measured)
            assertTrue(rig.delivered.isEmpty())
        }

    @Test
    fun `a text engine that fails gives a blank page and not a crash`() =
        runTest {
            val rig = Rig(this)
            val failing = ParagraphMeasurer { _, _ -> error("no layout") }

            rig.paginator.request(request(measurer = failing)) { rig.delivered += it }
            advanceUntilIdle()

            assertEquals(listOf(listOf(emptyList<ProseSlice>())), rig.delivered)
        }

    @Test
    fun `cancel drops a pass in flight`() =
        runTest {
            val rig = Rig(this)

            rig.paginator.request(request()) { rig.delivered += it }
            rig.paginator.cancel()
            advanceUntilIdle()

            assertTrue(rig.delivered.isEmpty())
            assertFalse(rig.paginator.busy)
        }
}
