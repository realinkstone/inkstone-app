package moe.boundless.data.library.updates

import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.SourceSweepStat
import moe.boundless.core.model.library.UpdateTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The last check over the production schema: the Flutter `LibraryUpdateStatusStore` and its sweep test, as a table. */
class SqlLibraryUpdateStatusStoreTest {
    @Test
    fun `a fresh database has no last check`() =
        runTest {
            withStatus { assertNull(store.status.first()) }
        }

    @Test
    fun `a recorded check reads back with every figure in its place`() =
        runTest {
            withStatus {
                val status = fullStatus()

                assertEquals(Outcome.Success(Unit), store.record(status))

                assertEquals(status, store.status.first())
            }
        }

    @Test
    fun `the sources keep the order they were recorded in`() =
        runTest {
            withStatus {
                store.record(fullStatus())

                assertEquals(
                    listOf("a", "b"),
                    store.status
                        .first()
                        ?.sources
                        ?.keys
                        ?.toList(),
                )
                assertEquals(
                    SourceSweepStat(10, 1, 21_000L, true),
                    store.status
                        .first()
                        ?.sources
                        ?.get("b"),
                )
            }
        }

    @Test
    fun `a new record replaces the one row`() =
        runTest {
            withStatus {
                store.record(fullStatus(at = 1L, trigger = UpdateTrigger.Launch))
                store.record(fullStatus(at = 2L, trigger = UpdateTrigger.Background).copy(checked = 7))

                val rows =
                    db.database.libraryUpdateStatusEntityQueries
                        .select()
                        .executeAsList()
                assertEquals(1, rows.size)
                assertEquals(UpdateTrigger.Background, store.status.first()?.trigger)
                assertEquals(7, store.status.first()?.checked)
            }
        }

    @Test
    fun `a record with no duration and no sources reads back plain`() =
        runTest {
            withStatus {
                store.record(fullStatus().copy(durationMs = null, sources = emptyMap()))

                val read = store.status.first()
                assertNull(read?.durationMs)
                assertEquals(emptyMap(), read?.sources)
            }
        }

    @Test
    fun `a later record clears the details of an earlier one`() =
        runTest {
            withStatus {
                store.record(fullStatus())
                store.record(
                    fullStatus().copy(
                        skippedMissing = 0,
                        skippedDisabled = 0,
                        skippedUnreachable = 0,
                        durationMs = null,
                        sources = emptyMap(),
                    ),
                )

                val read = store.status.first()
                assertEquals(0, read?.skippedUnreachable)
                assertNull(read?.durationMs)
                assertTrue(read?.sources?.isEmpty() == true)
            }
        }

    @Test
    fun `a row from before the details loads with empty details`() =
        runTest {
            withStatus {
                sql(
                    "INSERT INTO libraryUpdateStatusEntity (id, atEpochMillis, triggerName, checked, skipped, updated, failed) VALUES (0, 1790000000000, 'Launch', 10, 2, 3, 1)",
                )

                val read = store.status.first()
                assertEquals(10, read?.checked)
                assertEquals(UpdateTrigger.Launch, read?.trigger)
                assertEquals(0, read?.skippedUnreachable)
                assertNull(read?.durationMs)
                assertEquals(emptyMap(), read?.sources)
            }
        }

    @Test
    fun `a damaged source entry is dropped and the rest are kept`() =
        runTest {
            withStatus {
                store.record(fullStatus())
                sql(
                    """UPDATE libraryUpdateStatusEntity SET sourcesJson = '{"good":{"checked":2,"failed":0,"elapsedMs":5},"bad":"not a map","worse":{"checked":"x"}}'""",
                )

                val sources = store.status.first()?.sources
                assertEquals(listOf("good"), sources?.keys?.toList())
                assertEquals(SourceSweepStat(2, 0, 5L, false), sources?.get("good"))
            }
        }

    @Test
    fun `a sources text that does not parse reads as no sources`() =
        runTest {
            withStatus {
                store.record(fullStatus())
                sql("UPDATE libraryUpdateStatusEntity SET sourcesJson = '{broken'")
                assertEquals(emptyMap(), store.status.first()?.sources)

                sql("UPDATE libraryUpdateStatusEntity SET sourcesJson = '[1, 2]'")
                assertEquals(emptyMap(), store.status.first()?.sources)
            }
        }

    @Test
    fun `a trigger this build does not know reads as a manual check`() =
        runTest {
            withStatus {
                store.record(fullStatus(trigger = UpdateTrigger.Background))
                sql("UPDATE libraryUpdateStatusEntity SET triggerName = 'Teleport'")

                assertEquals(UpdateTrigger.Manual, store.status.first()?.trigger)
            }
        }

    @Test
    fun `watchers hear about each record and not about a repeat`() =
        runTest {
            withStatus {
                store.status.test {
                    assertNull(awaitItem())
                    store.record(fullStatus(at = 1L))
                    assertEquals(1L, awaitItem()?.atEpochMillis)
                    store.record(fullStatus(at = 1L))
                    store.record(fullStatus(at = 2L))
                    assertEquals(2L, awaitItem()?.atEpochMillis)
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `a refused write is a storage failure with the detail in the log and the old record kept`() =
        runTest {
            withStatus {
                store.record(fullStatus(at = 1L))
                driver.refusing = true

                val refused = store.record(fullStatus(at = 2L))

                driver.refusing = false
                val failure = assertIs<Outcome.Failure>(refused)
                assertIs<AppError.Storage>(failure.error)
                assertEquals(LogLevel.Error, log.entries.single().level)
                assertTrue(
                    log.entries
                        .single()
                        .message
                        .contains("disk is full"),
                )
                assertEquals(1L, store.status.first()?.atEpochMillis)
            }
        }
}
