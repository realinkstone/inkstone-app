package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.testing.FakeReadingHistory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryPaceTest {
    private class CountingHistory(
        private val inner: FakeReadingHistory,
    ) : ReadingHistory by inner {
        var reads = 0

        override val records: Flow<List<HistoryRecord>> = inner.records.onStart { reads += 1 }
    }

    private fun row(at: Long) =
        HistoryRecord(
            series = SeriesRef("s", "m"),
            chapterId = "c$at",
            sourceLabel = "S",
            title = "T",
            chapterLabel = "C",
            chapterIndex = 0,
            chapterNumber = 1.0,
            progressFraction = 0.1,
            timeReadMs = 1L,
            isNovel = false,
            timestampEpochMillis = at,
            updatedAtEpochMillis = at,
            coverUrl = null,
        )

    @Test
    fun `a burst of history writes reads the rows once per gap and the first read is at once`() =
        runTest {
            val fake = FakeReadingHistory()
            val history = CountingHistory(fake)
            val seen = ArrayList<Int>()
            val job = launch { history.recordsEvery(5.seconds).collect { seen += it.size } }
            runCurrent()
            assertEquals(1, history.reads)
            assertEquals(listOf(0), seen)

            repeat(20) {
                fake.seed(row(it + 1L))
                advanceTimeBy(100)
            }
            assertEquals(listOf(0), seen)
            assertEquals(1, history.reads)

            advanceTimeBy(5.seconds)
            assertEquals(20, seen.last())
            assertEquals(2, history.reads)
            job.cancel()
        }
}
