package moe.boundless.data.library.entries

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.LibraryDb
import moe.boundless.data.library.sql.STORAGE_FAILURE
import moe.boundless.data.library.testDispatchers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** How the repositories reach the database: refusals become outcomes or documented values, are logged, and cancellation passes. */
class StoreAccessTest {
    private val db = LibraryDb()
    private val log = InMemoryErrorLog()

    @AfterTest
    fun close() = db.close()

    private fun TestScope.access() = StoreAccess(db.database, testDispatchers(StandardTestDispatcher(testScheduler)), log)

    @Test
    fun `a write that succeeds comes back as its value`() =
        runTest {
            assertEquals(7, access().outcome("adding") { 3 + 4 }.value())
            assertTrue(log.entries.isEmpty())
        }

    @Test
    fun `a write that throws is the storage failure and is logged once with the detail`() =
        runTest {
            val result = access().outcome<Int>("adding") { throw IllegalStateException("disk is full") }

            assertEquals(AppError.Storage(STORAGE_FAILURE), result.error())
            val entry = log.entries.single()
            assertEquals(LogLevel.Error, entry.level)
            assertTrue("adding" in entry.message && "disk is full" in entry.message, entry.message)
        }

    @Test
    fun `a write never swallows cancellation`() =
        runTest {
            assertFailsWith<CancellationException> { access().outcome<Int>("adding") { throw CancellationException("stop") } }
            assertTrue(log.entries.isEmpty())
        }

    @Test
    fun `a refusal a block returns on purpose passes through unchanged and is not logged`() =
        runTest {
            val refusal = Outcome.Failure(AppError.InvalidInput("Category name cannot be empty"))

            val result = access().outcomeOf<Int>("naming") { refusal }

            assertEquals(refusal, result)
            assertTrue(log.entries.isEmpty())
        }

    @Test
    fun `a block that returns success passes its value through outcomeOf`() =
        runTest {
            assertEquals(5, access().outcomeOf("naming") { Outcome.Success(5) }.value())
        }

    @Test
    fun `a read that throws gives the fallback and logs once`() =
        runTest {
            val read = access().read("reading", fallback = -1) { error("broken page") }

            assertEquals(-1, read)
            assertTrue("broken page" in log.entries.single().message)
        }

    @Test
    fun `a read never swallows cancellation`() =
        runTest {
            assertFailsWith<CancellationException> { access().read("reading", fallback = 0) { throw CancellationException("stop") } }
        }

    @Test
    fun `a flow that fails before it delivers gives the fallback and ends`() =
        runTest {
            val source = flow<Int> { throw IllegalStateException("no table") }

            assertEquals(listOf(9), access().guarded("watching", 9, source).toList())
            assertEquals(1, log.entries.size)
        }

    @Test
    fun `a flow that fails after it delivered keeps what it delivered and logs`() =
        runTest {
            val source =
                flow {
                    emit(1)
                    emit(2)
                    throw IllegalStateException("late")
                }

            assertEquals(listOf(1, 2), access().guarded("watching", 9, source).toList())
            assertEquals(1, log.entries.size)
        }

    @Test
    fun `a flow that works passes through untouched`() =
        runTest {
            assertEquals(listOf(1, 2, 3), access().guarded("watching", 9, flow { for (i in 1..3) emit(i) }).toList())
            assertTrue(log.entries.isEmpty())
        }

    @Test
    fun `a flow never swallows cancellation or an error that is not an exception`() =
        runTest {
            assertFailsWith<CancellationException> {
                access()
                    .guarded(
                        "watching",
                        9,
                        flow<Int> { throw CancellationException("stop") },
                    ).first()
            }
            assertFailsWith<AssertionError> { access().guarded("watching", 9, flow<Int> { throw AssertionError("bug") }).first() }
            assertTrue(log.entries.isEmpty())
        }

    @Test
    fun `a failure of the collector is not mistaken for a failure of the database`() =
        runTest {
            val guarded = access().guarded("watching", 9, flow { emit(1) })

            assertFailsWith<IllegalArgumentException> { guarded.collect { throw IllegalArgumentException("collector") } }
            assertTrue(log.entries.isEmpty())
        }
}
