package moe.boundless.data.library.history

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistoryRemoval
import moe.boundless.data.library.RecordResult
import moe.boundless.data.library.sql.STORAGE_FAILURE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A database that refuses: the reads give null, an empty list or zero, write calls give a storage failure, all log once, none throw. */
class HistoryFailureTest {
    private val a = SeriesRef("src", "a")

    private fun HistoryEnv.assertLoggedOnce(how: String) {
        assertEquals(1, log.entries.size, "$how ${log.entries}")
        assertEquals(LogLevel.Error, log.entries.single().level)
    }

    @Test
    fun `the anchor of a title is null and logged once`() =
        runTest {
            withBrokenDatabases { how ->
                assertNull(history.anchorFor(a), how)
                assertLoggedOnce(how)
            }
        }

    @Test
    fun `the records of a title are an empty list and logged once`() =
        runTest {
            withBrokenDatabases { how ->
                assertEquals(emptyList(), history.recordsFor(a), how)
                assertLoggedOnce(how)
            }
        }

    @Test
    fun `the place in a chapter is null and logged once`() =
        runTest {
            withBrokenDatabases { how ->
                assertNull(history.positionOf(ChapterRef(a, "c1")), how)
                assertLoggedOnce(how)
            }
        }

    @Test
    fun `the records flow gives an empty list and logs once`() =
        runTest {
            withBrokenDatabases { how ->
                assertEquals(emptyList(), history.records.first(), how)
                assertLoggedOnce(how)
            }
        }

    @Test
    fun `the total flow gives zero and logs once`() =
        runTest {
            withBrokenDatabases { how ->
                assertEquals(0L, history.totalTimeReadMs.first(), how)
                assertLoggedOnce(how)
            }
        }

    @Test
    fun `the anchor flow gives null and logs once`() =
        runTest {
            withBrokenDatabases { how ->
                assertNull(history.observeAnchor(a).first(), how)
                assertLoggedOnce(how)
            }
        }

    @Test
    fun `every write is the storage failure and is logged once`() =
        runTest {
            val calls: List<suspend HistoryEnv.() -> Any?> =
                listOf(
                    { history.record(session(a, "c1")) },
                    { history.addReadingTime(ChapterRef(a, "c1"), 5L, sourceAlwaysIncognito = false) },
                    { history.remove(record(a, "c1", at = 1L)) },
                    { history.removeTitle(a) },
                    { history.clear(HistoryClearRange.Today, 10L, 5L) },
                    { history.clear(HistoryClearRange.NotInLibrary, 10L, 5L) },
                    { history.clear(HistoryClearRange.Everything, 10L, 5L) },
                    { history.restore(HistoryRemoval(listOf(record(a, "c1", at = 1L)), 0L)) },
                )
            for ((index, call) in calls.withIndex()) {
                withBrokenDatabases { how ->
                    val failure = assertIs<Outcome.Failure>(call(), "call $index $how")
                    assertEquals(AppError.Storage(STORAGE_FAILURE), failure.error)
                    assertLoggedOnce("call $index $how")
                }
            }
        }

    @Test
    fun `an incognito record does not touch the database and so does not fail`() =
        runTest {
            withBrokenDatabases { how ->
                incognito.set(true)

                assertEquals(RecordResult.Incognito, history.record(session(a, "c1")).value(), how)
                assertTrue(log.entries.isEmpty())
            }
        }
}
