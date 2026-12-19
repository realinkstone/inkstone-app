package moe.boundless.kmp.updates

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.testing.FakeLibraryUpdatePreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryUpdateSchedulingTest {
    private val scheduler = RecordingScheduler()
    private val runner = FakeLibraryUpdateRunner()
    private val errorLog = InMemoryErrorLog()

    private fun TestScope.install(preferences: FakeLibraryUpdatePreferences) {
        LibraryUpdateScheduling.start(
            scope = backgroundScope,
            preferences = preferences,
            statusStore = FakeLibraryUpdateStatusStore(),
            runner = runner,
            errorLog = errorLog,
            scheduler = scheduler,
            readConditions = { DeviceConditions() },
            clock = FakeClock(),
        )
    }

    @Test
    fun `the plan of the settings is applied at start`() =
        runTest {
            install(FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6)))

            runCurrent()

            assertEquals(listOf(register(360)), scheduler.actions)
        }

    @Test
    fun `automatic checks off at start cancel any work left from before`() =
        runTest {
            install(FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = false)))

            runCurrent()

            assertEquals(listOf<ScheduleAction>(ScheduleAction.Cancel("library-update")), scheduler.actions)
        }

    @Test
    fun `turning automatic checks on registers the work`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = false))
            install(preferences)
            runCurrent()

            preferences.update { it.copy(autoCheckEnabled = true) }
            runCurrent()

            assertEquals(listOf(ScheduleAction.Cancel("library-update"), register(720)), scheduler.actions)
        }

    @Test
    fun `turning automatic checks off cancels the work`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true))
            install(preferences)
            runCurrent()

            preferences.update { it.copy(autoCheckEnabled = false) }
            runCurrent()

            assertEquals(listOf(register(720), ScheduleAction.Cancel("library-update")), scheduler.actions)
        }

    @Test
    fun `a changed interval replaces the work`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6))
            install(preferences)
            runCurrent()

            preferences.update { it.copy(checkIntervalHours = 24) }
            runCurrent()

            assertEquals(listOf(register(360), register(1440)), scheduler.actions)
        }

    @Test
    fun `a changed unmetered switch replaces the work`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true))
            install(preferences)
            runCurrent()

            preferences.update { it.copy(unmeteredOnly = true) }
            runCurrent()

            assertEquals(listOf(register(720), register(720, unmetered = true)), scheduler.actions)
        }

    @Test
    fun `the same plan twice is one request`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6))
            install(preferences)
            runCurrent()

            preferences.update { it.copy(checkIntervalHours = 6) }
            preferences.update { it.copy(notifyOnNewChapters = false, smartSkip = true) }
            runCurrent()

            assertEquals(listOf(register(360)), scheduler.actions)
        }

    @Test
    fun `changing the interval while automatic checks are off asks for nothing more`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = false))
            install(preferences)
            runCurrent()

            preferences.update { it.copy(checkIntervalHours = 3) }
            preferences.update { it.copy(unmeteredOnly = true) }
            runCurrent()

            assertEquals(listOf<ScheduleAction>(ScheduleAction.Cancel("library-update")), scheduler.actions)
        }

    @Test
    fun `a scheduler that fails is logged and the next change still applies`() =
        runTest {
            val preferences = FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6))
            scheduler.failNext = IllegalStateException("WorkManager is not initialized")
            install(preferences)
            runCurrent()

            preferences.update { it.copy(checkIntervalHours = 12) }
            runCurrent()

            assertEquals(listOf(register(720)), scheduler.actions)
            val entry = errorLog.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertTrue("WorkManager is not initialized" in entry.message, entry.message)
        }

    @Test
    fun `the launch check runs ten seconds after start`() =
        runTest {
            install(FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = true)))

            advanceTimeBy(10.seconds - 1.milliseconds)
            runCurrent()
            assertTrue(runner.requests.isEmpty(), "ran before ten seconds")

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(listOf(UpdateTrigger.Launch), runner.requests.map { it.trigger })
        }

    @Test
    fun `the launch check does not run when automatic checks are off`() =
        runTest {
            install(FakeLibraryUpdatePreferences(LibraryUpdateSettings(autoCheckEnabled = false)))

            advanceTimeBy(30.seconds)
            runCurrent()

            assertTrue(runner.requests.isEmpty())
        }
}
