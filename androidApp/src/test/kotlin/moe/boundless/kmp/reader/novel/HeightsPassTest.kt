package moe.boundless.kmp.reader.novel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.reader.novel.LineMetric
import moe.boundless.core.model.reader.novel.ParagraphMeasurer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HeightsPassTest {
    private val lineOf = ParagraphMeasurer { text, _ -> (text.indices step 8).map { LineMetric(it, minOf(it + 8, text.length), 10.0) } }

    @Test
    fun `every paragraph gets the sum of its line heights`() =
        runTest {
            val pass = HeightsPass(this, StandardTestDispatcher(testScheduler))
            var got: DoubleArray? = null

            pass.request(listOf("aaaaaaaabbbbbbbb", "cc", "dddddddddddddddddddddddd"), lineOf, 80.0) { got = it }
            advanceUntilIdle()

            assertContentEquals(doubleArrayOf(20.0, 10.0, 30.0), got)
        }

    @Test
    fun `a newer request drops the one before it`() =
        runTest {
            val pass = HeightsPass(this, StandardTestDispatcher(testScheduler))
            val got = mutableListOf<Int>()

            pass.request(listOf("a", "b"), lineOf, 80.0) { got += it.size }
            pass.request(listOf("a", "b", "c"), lineOf, 80.0) { got += it.size }
            advanceUntilIdle()

            assertEquals(listOf(3), got)
        }

    @Test
    fun `cancel delivers nothing and a failing measurer is quiet`() =
        runTest {
            val pass = HeightsPass(this, StandardTestDispatcher(testScheduler))
            val got = mutableListOf<Int>()

            pass.request(listOf("a"), lineOf, 80.0) { got += it.size }
            pass.cancel()
            pass.request(listOf("a"), { _, _ -> error("no layout") }, 80.0) { got += it.size }
            advanceUntilIdle()

            assertTrue(got.isEmpty())
        }
}
