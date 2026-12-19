package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals

/** The cap of 3000 rows: the oldest are trimmed into the bank, so the total of reading time never drops. */
class HistoryCapTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")
    private val c = SeriesRef("src", "c")

    @Test
    fun `the table keeps three thousand rows and banks the time of the oldest`() =
        runTest {
            withHistory {
                seedRows(3000, ms = 1L)
                assertEquals(3000L, total())

                open(a, "fresh", at = 100_000_000_001L)

                assertEquals(3000L, rowCount())
                assertEquals(null, row(SeriesRef("src", "m0"), "c0"))
                assertEquals("fresh", chapterIds().first())
                assertEquals(1L, bank())
                assertEquals(3000L, total())
            }
        }

    @Test
    fun `a table under the cap trims nothing`() =
        runTest {
            withHistory {
                seedRows(2999, ms = 1L)

                open(a, "fresh", at = 100_000_000_001L)

                assertEquals(3000L, rowCount())
                assertEquals(0L, bank())
            }
        }

    @Test
    fun `chapters trimmed out of history keep their time in the total`() =
        runTest {
            withHistory(cap = 4) {
                for (i in 1..6) {
                    open(a, "c$i", at = i * 1_000L)
                    read(a, "c$i", 1_000L)
                }

                assertEquals(4L, rowCount())
                assertEquals(listOf("c6", "c5", "c4", "c3"), chapterIds())
                assertEquals(2_000L, bank())
                assertEquals(6_000L, total())
            }
        }

    @Test
    fun `the total never drops on the way`() =
        runTest {
            withHistory(cap = 3) {
                var last = 0L
                for (i in 1..12) {
                    open(a, "c$i", at = i * 100L)
                    read(a, "c$i", 7L)
                    assertEquals(true, total() >= last, "step $i")
                    last = total()
                }
                assertEquals(84L, total())
            }
        }

    @Test
    fun `rewriting a chapter that is already there trims nothing`() =
        runTest {
            withHistory(cap = 2) {
                open(a, "c1", at = 1_000L)
                open(a, "c2", at = 2_000L)
                read(a, "c1", 500L)

                open(a, "c1", at = 3_000L, progress = 0.9)

                assertEquals(listOf("c1", "c2"), chapterIds())
                assertEquals(0L, bank())
                assertEquals(500L, row(a, "c1")!!.timeReadMs)
            }
        }

    @Test
    fun `of rows read at one moment the one listed last is trimmed`() =
        runTest {
            withHistory(cap = 2) {
                open(a, "c1", at = 100L)
                open(a, "c2", at = 100L)

                open(a, "c3", at = 200L)

                assertEquals(listOf("c3", "c1"), chapterIds())
            }
        }

    @Test
    fun `trimming the only row of a saved title takes its last read time back to nothing`() =
        runTest {
            withHistory(cap = 2) {
                db.save(a, known = 10)
                db.save(c, known = 10)
                open(a, "c1", at = 100L, progress = 0.5)
                assertEquals(100L, entry(a).lastReadAtEpochMillis)

                open(b, "c1", at = 200L)
                open(c, "c1", at = 300L, progress = 0.2)

                assertEquals(listOf(c, b), history.records.first().map { it.series })
                assertEquals(0L, entry(a).lastReadAtEpochMillis)
                assertEquals(0L, entry(a).progressPermille)
                assertEquals(300L, entry(c).lastReadAtEpochMillis)
                assertEquals(20L, entry(c).progressPermille)
            }
        }

    @Test
    fun `a saved title keeps the older row that is left when its newest row is trimmed`() =
        runTest {
            withHistory(cap = 2) {
                db.save(a, known = 10)
                open(a, "old", at = 100L, progress = 0.4)
                open(a, "new", at = 200L, progress = 0.8)
                assertEquals(200L, entry(a).lastReadAtEpochMillis)

                // Two newer rows push both of its rows out, one at a time.
                open(b, "x", at = 300L)
                assertEquals(200L, entry(a).lastReadAtEpochMillis)
                assertEquals(80L, entry(a).progressPermille)
                open(b, "y", at = 400L)
                assertEquals(0L, entry(a).lastReadAtEpochMillis)
            }
        }
}
