package moe.boundless.data.library.history

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.data.library.sql.STORAGE_FAILURE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A call whose second step fails leaves nothing half done: [moe.boundless.data.library.entries.FlakyDriver] lets a number of
 * statements through and then refuses, and the transaction takes back what already ran. The caller hears a storage failure and
 * the log keeps the detail.
 */
class HistoryAtomicityTest {
    private val a = SeriesRef("src", "a")
    private val b = SeriesRef("src", "b")
    private val now = 1_000_000_000_000L

    private fun HistoryEnv.failAfter(statements: Int) {
        driver.failAfter = statements
    }

    private fun HistoryEnv.recover() {
        driver.failAfter = -1
    }

    private fun HistoryEnv.assertRefused(result: Outcome<*>) {
        assertEquals(AppError.Storage(STORAGE_FAILURE), result.error())
        assertEquals(1, log.entries.size)
        assertTrue("disk is full" in log.entries.single().message)
    }

    /** Two timed rows of one title and one of another, a saved entry for the first title, and some banked time. */
    private suspend fun HistoryEnv.seed() {
        db.save(a, known = 10)
        open(a, "c1", at = now - 10_000L, progress = 0.3)
        open(a, "c2", at = now - 5_000L, progress = 0.6)
        open(b, "c1", at = now - 1_000L)
        read(a, "c1", 1_000L)
        read(a, "c2", 2_000L)
        read(b, "c1", 4_000L)
        db.database.historyBankEntityQueries.addToBank(900L)
    }

    @Test
    fun `a record that fails to bank a trimmed row writes neither`() =
        runTest {
            withHistory(cap = 2) {
                open(a, "c1", at = 1_000L)
                open(a, "c2", at = 2_000L)
                read(a, "c1", 700L)
                val before = snapshot()

                failAfter(1)
                val result = history.record(session(a, "c3"))
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
            }
        }

    @Test
    fun `a record that fails to refresh the title writes no row`() =
        runTest {
            withHistory {
                db.save(a, known = 10)
                val before = snapshot()

                failAfter(1)
                val result = history.record(session(a, "c1", progress = 0.5))
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
                assertEquals(0L, entry(a).lastReadAtEpochMillis)
            }
        }

    @Test
    fun `a reading time that fails writes nothing`() =
        runTest {
            withHistory {
                open(a, "c1")
                val before = snapshot()

                failAfter(0)
                val result = history.addReadingTime(ChapterRef(a, "c1"), 5_000L, sourceAlwaysIncognito = false)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
            }
        }

    @Test
    fun `removing a chapter that fails to bank its time removes nothing`() =
        runTest {
            withHistory {
                seed()
                val before = snapshot()
                val target = history.recordsFor(a).last()

                failAfter(1)
                val result = history.remove(target)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
            }
        }

    @Test
    fun `removing a chapter that fails to refresh the title removes nothing`() =
        runTest {
            withHistory {
                seed()
                val before = snapshot()
                val lastRead = entry(a).lastReadAtEpochMillis
                val target = history.recordsFor(a).first()

                failAfter(2)
                val result = history.remove(target)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
                assertEquals(lastRead, entry(a).lastReadAtEpochMillis)
            }
        }

    @Test
    fun `removing a title that fails to bank its time removes nothing`() =
        runTest {
            withHistory {
                seed()
                val before = snapshot()

                failAfter(1)
                val result = history.removeTitle(a)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
            }
        }

    @Test
    fun `every range that fails to bank its time removes nothing`() =
        runTest {
            for (range in listOf(HistoryClearRange.Last2Hours, HistoryClearRange.Today, HistoryClearRange.NotInLibrary)) {
                withHistory {
                    seed()
                    val before = snapshot()

                    failAfter(1)
                    val result = history.clear(range, now, now - 20_000L)
                    recover()

                    assertRefused(result)
                    assertEquals(before, snapshot(), range.name)
                }
            }
        }

    @Test
    fun `clearing everything that fails to zero the bank removes nothing`() =
        runTest {
            withHistory {
                seed()
                val before = snapshot()

                failAfter(1)
                val result = history.clear(HistoryClearRange.Everything, now, now)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
                assertEquals(900L, bank())
            }
        }

    @Test
    fun `restoring that fails on the second row restores neither`() =
        runTest {
            withHistory {
                seed()
                val removal = history.removeTitle(a).value()
                val before = snapshot()

                failAfter(1)
                val result = history.restore(removal)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
            }
        }

    @Test
    fun `restoring that fails to move the bank restores nothing`() =
        runTest {
            withHistory {
                seed()
                val removal = history.removeTitle(a).value()
                val before = snapshot()

                // Two rows go in, then the bank is rewritten.
                failAfter(2)
                val result = history.restore(removal)
                recover()

                assertRefused(result)
                assertEquals(before, snapshot())
            }
        }

    @Test
    fun `after a refusal the same call works again`() =
        runTest {
            withHistory {
                seed()
                val removal = history.removeTitle(a).value()

                failAfter(1)
                history.restore(removal)
                recover()

                assertEquals(2, history.restore(removal).value())
                assertEquals(3L, rowCount())
            }
        }

    @Test
    fun `an empty removal never reaches the database`() =
        runTest {
            withHistory {
                failAfter(0)

                assertEquals(0, history.restore(HistoryRemoval(emptyList(), 0L)).value())
                assertEquals(0, log.entries.size)
            }
        }
}
