package moe.boundless.desktop.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.testing.FakeLibraryUpdatePreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopUpdateSchedulingTest {
    private class Recorder : ErrorLog {
        val entries = mutableListOf<String>()

        override fun record(
            message: String,
            level: LogLevel,
            source: String?,
        ) {
            entries += message
        }
    }

    private class Now(
        var millis: Long = 0L,
    ) : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(millis)
    }

    private val runner = FakeLibraryUpdateRunner()
    private val log = Recorder()
    private val clock = Now()

    private fun status(atEpochMillis: Long) = LibraryUpdateStatus(atEpochMillis, UpdateTrigger.Manual, 1, 0, 0, 0, 0, 0, 0, 10L, emptyMap())

    @Test
    fun `a launch check is asked for a short while after the start and not before`() =
        runTest {
            DesktopUpdateScheduling.start(
                backgroundScope,
                FakeLibraryUpdatePreferences(),
                FakeLibraryUpdateStatusStore(),
                runner,
                log,
                clock,
            )

            advanceTimeBy(DesktopUpdateScheduling.LAUNCH_DELAY - 1.seconds)
            runCurrent()
            assertEquals(emptyList(), runner.requests)

            advanceTimeBy(2.seconds)
            runCurrent()
            assertEquals(listOf(UpdateTrigger.Launch), runner.requests.map { it.trigger })
        }

    @Test
    fun `with auto check on a check runs each interval after the launch check`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6))
            DesktopUpdateScheduling.start(backgroundScope, preferences, FakeLibraryUpdateStatusStore(), runner, log, clock)

            advanceTimeBy(DesktopUpdateScheduling.LAUNCH_DELAY + 1.seconds)
            runCurrent()
            assertEquals(listOf(UpdateTrigger.Launch), runner.requests.map { it.trigger })

            advanceTimeBy(6.hours)
            runCurrent()
            assertEquals(listOf(UpdateTrigger.Launch, UpdateTrigger.Background), runner.requests.map { it.trigger })

            advanceTimeBy(6.hours)
            runCurrent()
            assertEquals(3, runner.requests.size)
        }

    @Test
    fun `with auto check off nothing runs in the background`() =
        runTest {
            DesktopUpdateScheduling.start(
                backgroundScope,
                FakeLibraryUpdatePreferences(),
                FakeLibraryUpdateStatusStore(),
                runner,
                log,
                clock,
            )

            advanceTimeBy(DesktopUpdateScheduling.LAUNCH_DELAY + 24.hours)
            runCurrent()

            assertEquals(listOf(UpdateTrigger.Launch), runner.requests.map { it.trigger })
        }

    @Test
    fun `turning auto check on later starts the interval from then`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences()
            DesktopUpdateScheduling.start(backgroundScope, preferences, FakeLibraryUpdateStatusStore(), runner, log, clock)
            advanceTimeBy(DesktopUpdateScheduling.LAUNCH_DELAY + 1.seconds)
            runCurrent()

            preferences.update { it.copy(autoCheckEnabled = true, checkIntervalHours = 3) }
            runCurrent()
            advanceTimeBy(3.hours - 1.minutes)
            runCurrent()
            assertEquals(1, runner.requests.size)

            advanceTimeBy(2.minutes)
            runCurrent()
            assertEquals(UpdateTrigger.Background, runner.requests.last().trigger)
        }

    @Test
    fun `a failed check is written to the log and the watch carries on`() =
        runTest {
            runner.failWith = AppError.Network("No connection.")
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 1))
            DesktopUpdateScheduling.start(backgroundScope, preferences, FakeLibraryUpdateStatusStore(), runner, log, clock)

            advanceTimeBy(DesktopUpdateScheduling.LAUNCH_DELAY + 1.hours + 1.seconds)
            runCurrent()

            assertEquals(2, runner.requests.size)
            assertTrue(log.entries.all { "No connection." in it })
            assertEquals(2, log.entries.size)
        }

    @Test
    fun `the wait is what is left of the interval since the last check and never less than a minute`() {
        val interval = 6.hours
        val now = 10 * 3_600_000L

        assertEquals(interval, DesktopUpdateScheduling.untilNext(null, interval, now))
        assertEquals(1.hours, DesktopUpdateScheduling.untilNext(now - 5 * 3_600_000L, interval, now))
        assertEquals(DesktopUpdateScheduling.MIN_WAIT, DesktopUpdateScheduling.untilNext(now - 7 * 3_600_000L, interval, now))
        assertEquals(
            DesktopUpdateScheduling.MIN_WAIT,
            DesktopUpdateScheduling.untilNext(now - interval.inWholeMilliseconds + 5_000, interval, now),
        )
        // A last check dated in the future, from a clock that moved back, waits one interval and not longer.
        assertEquals(interval, DesktopUpdateScheduling.untilNext(now + 3_600_000L, interval, now))
    }

    @Test
    fun `the status of the last check sets when the next one is due`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 2))
            clock.millis = 10 * 3_600_000L
            val store = FakeLibraryUpdateStatusStore(status(clock.millis - 3_600_000L))
            DesktopUpdateScheduling.start(backgroundScope, preferences, store, runner, log, clock, launchDelay = 1.seconds)

            advanceTimeBy(2.seconds)
            runCurrent()
            assertEquals(1, runner.requests.size)

            // The last check was an hour ago and the interval is two hours, so the next one is due in an hour.
            advanceTimeBy(59.minutes)
            runCurrent()
            assertEquals(1, runner.requests.size)
            advanceTimeBy(2.minutes)
            runCurrent()
            assertEquals(2, runner.requests.size)
        }
}
