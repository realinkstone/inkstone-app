package moe.boundless.kmp.updates

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.NetworkKind
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class BackgroundCheckTest {
    private val errorLog = InMemoryErrorLog()
    private val posted = mutableListOf<NewChaptersNotification>()

    private suspend fun check(
        runner: LibraryUpdateRunner,
        conditions: () -> DeviceConditions = { DeviceConditions() },
        post: (NewChaptersNotification) -> Unit = { posted += it },
    ) = BackgroundCheck.run(runner, errorLog, conditions, post)

    @Test
    fun `the check is a background check with nine minutes and the conditions it read`() =
        runTest {
            val runner = FakeLibraryUpdateRunner()
            val cellular = DeviceConditions(network = NetworkKind.Cellular, metered = true)

            check(runner, conditions = { cellular })

            val request = runner.requests.single()
            assertEquals(UpdateTrigger.Background, request.trigger)
            assertEquals(9.minutes, request.budget)
            assertEquals(cellular, request.conditions)
        }

    @Test
    fun `the notification of the report is posted`() =
        runTest {
            val summary = groupedSummary()

            check(FakeLibraryUpdateRunner(reportWith(notification = summary)))

            assertEquals(listOf<NewChaptersNotification>(summary), posted)
        }

    @Test
    fun `a report with no notification posts nothing`() =
        runTest {
            check(FakeLibraryUpdateRunner(reportWith(notification = null)))

            assertTrue(posted.isEmpty())
            assertTrue(errorLog.entries.isEmpty())
        }

    @Test
    fun `a failed check is written to the error log and posts nothing`() =
        runTest {
            val runner = FakeLibraryUpdateRunner(reportWith(notification = groupedSummary()))
            runner.failWith = AppError.Network("No connection.")

            check(runner)

            assertTrue(posted.isEmpty())
            val entry = errorLog.entries.single()
            assertEquals(LogLevel.Error, entry.level)
            assertTrue("No connection." in entry.message, entry.message)
        }

    @Test
    fun `titles that failed leave one warning with the counts`() =
        runTest {
            check(FakeLibraryUpdateRunner(reportWith(checked = 10, failed = 2)))

            val entry = errorLog.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("Background library update check failed for 2 of 10 checked titles.", entry.message)
        }

    @Test
    fun `a runner that throws is written to the error log and does not escape`() =
        runTest {
            check(ThrowingRunner(IllegalStateException("the database is locked")))

            val entry = errorLog.entries.single()
            assertEquals(LogLevel.Error, entry.level)
            assertTrue("the database is locked" in entry.message, entry.message)
            assertTrue(posted.isEmpty())
        }

    @Test
    fun `a conditions reader that throws is written to the error log`() =
        runTest {
            val runner = FakeLibraryUpdateRunner()

            check(runner, conditions = { throw SecurityException("no network state") })

            assertTrue(runner.requests.isEmpty())
            assertTrue("no network state" in errorLog.entries.single().message)
        }

    @Test
    fun `a poster that throws is written to the error log`() =
        runTest {
            check(FakeLibraryUpdateRunner(reportWith(notification = groupedSummary())), post = { error("the channel is gone") })

            assertTrue("the channel is gone" in errorLog.entries.single().message)
        }

    @Test
    fun `cancellation is rethrown and not logged`() =
        runTest {
            assertFailsWith<CancellationException> { check(ThrowingRunner(CancellationException("stopped"))) }

            assertTrue(errorLog.entries.isEmpty())
            assertTrue(posted.isEmpty())
        }
}
