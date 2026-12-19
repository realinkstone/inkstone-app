package moe.boundless.kmp.updates

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.NetworkKind
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.testing.FakeLibraryUpdatePreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class LaunchCheckPolicyTest {
    private val clock = FakeClock()
    private val runner = FakeLibraryUpdateRunner()
    private val errorLog = InMemoryErrorLog()
    private var conditions = DeviceConditions()
    private var conditionReads = 0

    private fun policy(
        settings: LibraryUpdateSettings = LibraryUpdateSettings(autoCheckEnabled = true),
        status: LibraryUpdateStatus? = null,
    ): LaunchCheckPolicy =
        LaunchCheckPolicy(
            preferences = FakeLibraryUpdatePreferences(settings),
            statusStore = FakeLibraryUpdateStatusStore(status),
            runner = runner,
            errorLog = errorLog,
            readConditions = {
                conditionReads++
                conditions
            },
            clock = clock,
        )

    private fun lastCheckAgo(
        ago: Duration,
        trigger: UpdateTrigger = UpdateTrigger.Background,
    ): LibraryUpdateStatus =
        LibraryUpdateStatus(
            atEpochMillis = (clock.now() - ago).toEpochMilliseconds(),
            trigger = trigger,
            checked = 10,
            skipped = 0,
            updated = 0,
            failed = 0,
            skippedMissing = 0,
            skippedDisabled = 0,
            skippedUnreachable = 0,
            durationMs = 1_000L,
            sources = emptyMap(),
        )

    @Test
    fun `a launch check runs once when nothing ran before`() =
        runTest {
            val ran = policy().runIfDue()

            assertTrue(ran)
            assertEquals(listOf(UpdateTrigger.Launch), runner.requests.map { it.trigger })
        }

    @Test
    fun `the launch request has no time limit and carries the conditions it read`() =
        runTest {
            conditions = DeviceConditions(network = NetworkKind.Cellular, metered = true)

            policy().runIfDue()

            val request = runner.requests.single()
            assertNull(request.budget)
            assertEquals(conditions, request.conditions)
        }

    @Test
    fun `a launch check is skipped when automatic checks are off`() =
        runTest {
            assertFalse(policy(LibraryUpdateSettings(autoCheckEnabled = false)).runIfDue())

            assertTrue(runner.requests.isEmpty())
        }

    @Test
    fun `a launch check is skipped while power saving`() =
        runTest {
            conditions = DeviceConditions(powerSaving = true)

            assertFalse(policy().runIfDue())

            assertTrue(runner.requests.isEmpty())
        }

    @Test
    fun `a launch check is skipped without a connection`() =
        runTest {
            conditions = DeviceConditions(network = NetworkKind.None)

            assertFalse(policy().runIfDue())

            assertTrue(runner.requests.isEmpty())
        }

    @Test
    fun `wifi only skips a cellular connection`() =
        runTest {
            conditions = DeviceConditions(network = NetworkKind.Cellular, metered = true)

            assertFalse(policy(LibraryUpdateSettings(autoCheckEnabled = true, wifiOnly = true)).runIfDue())

            assertTrue(runner.requests.isEmpty())
        }

    @Test
    fun `unmetered only skips a metered connection`() =
        runTest {
            conditions = DeviceConditions(metered = true)

            assertFalse(policy(LibraryUpdateSettings(autoCheckEnabled = true, unmeteredOnly = true)).runIfDue())

            assertTrue(runner.requests.isEmpty())
        }

    @Test
    fun `a launch check is skipped when the last check is newer than the interval`() =
        runTest {
            val settings = LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 12)

            assertFalse(policy(settings, lastCheckAgo(11.hours + 59.minutes)).runIfDue())

            assertTrue(runner.requests.isEmpty())
        }

    @Test
    fun `a launch check runs once the interval has passed on the clock`() =
        runTest {
            val settings = LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 12)
            val status = lastCheckAgo(11.hours)
            val launch = policy(settings, status)

            assertFalse(launch.runIfDue())
            clock.advance(1.hours)
            assertTrue(launch.runIfDue())

            assertEquals(1, runner.requests.size)
        }

    @Test
    fun `a last check dated in the future does not block the launch check`() =
        runTest {
            assertTrue(policy(status = lastCheckAgo((-3).hours)).runIfDue())

            assertEquals(1, runner.requests.size)
        }

    @Test
    fun `the conditions are read when the check runs`() =
        runTest {
            val launch = policy()
            assertEquals(0, conditionReads)

            launch.runIfDue()

            assertEquals(1, conditionReads)
        }

    @Test
    fun `a failed run is written to the error log as a warning`() =
        runTest {
            runner.failWith = AppError.Network("The source did not answer.")

            assertTrue(policy().runIfDue())

            val entry = errorLog.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertTrue("The source did not answer." in entry.message, entry.message)
        }

    @Test
    fun `a run that works leaves the error log empty`() =
        runTest {
            policy().runIfDue()

            assertTrue(errorLog.entries.isEmpty())
        }
}
