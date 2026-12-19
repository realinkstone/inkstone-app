package moe.boundless.kmp.updates

import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.SchedulePlan
import moe.boundless.core.model.library.UpdateSchedule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SchedulePlanMappingTest {
    private fun actionFor(settings: LibraryUpdateSettings): ScheduleAction = SchedulePlanMapping.of(UpdateSchedule.plan(settings))

    @Test
    fun `the interval in hours becomes the repeat in minutes`() {
        val expected = mapOf(1 to 60L, 3 to 180L, 6 to 360L, 12 to 720L, 24 to 1440L)

        for ((hours, minutes) in expected) {
            val settings = LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = hours)
            assertEquals(register(minutes), actionFor(settings), "at $hours hours")
        }
    }

    @Test
    fun `the unmetered switch becomes the unmetered constraint`() {
        val on = actionFor(LibraryUpdateSettings(autoCheckEnabled = true, unmeteredOnly = true))
        val off = actionFor(LibraryUpdateSettings(autoCheckEnabled = true, unmeteredOnly = false))

        assertEquals(register(720, unmetered = true), on)
        assertEquals(register(720, unmetered = false), off)
    }

    @Test
    fun `automatic checks off cancel the work`() {
        val action = actionFor(LibraryUpdateSettings(autoCheckEnabled = false, checkIntervalHours = 6, unmeteredOnly = true))

        assertEquals(ScheduleAction.Cancel("library-update"), action)
    }

    @Test
    fun `the work has one unique name and replaces the existing work`() {
        val action = actionFor(LibraryUpdateSettings(autoCheckEnabled = true))

        val spec = (action as ScheduleAction.Register).spec
        assertEquals("library-update", spec.uniqueName)
        assertEquals(WorkPolicy.Update, spec.policy)
    }

    @Test
    fun `a changed interval is a different request`() {
        val before = actionFor(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6))
        val after = actionFor(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 12))

        assertNotEquals(before, after)
    }

    @Test
    fun `the same settings make an equal request`() {
        val settings = LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6)

        assertEquals(actionFor(settings), actionFor(settings.copy()))
    }

    @Test
    fun `a setting the job does not use leaves the request equal`() {
        val before = actionFor(LibraryUpdateSettings(autoCheckEnabled = true, notifyOnNewChapters = true, smartSkip = false))
        val after = actionFor(LibraryUpdateSettings(autoCheckEnabled = true, notifyOnNewChapters = false, smartSkip = true))

        assertEquals(before, after)
    }

    @Test
    fun `a disabled plan is the same cancel whatever the interval was`() {
        val first = actionFor(LibraryUpdateSettings(autoCheckEnabled = false, checkIntervalHours = 1))
        val second = actionFor(LibraryUpdateSettings(autoCheckEnabled = false, checkIntervalHours = 24, unmeteredOnly = true))

        assertEquals(first, second)
    }

    @Test
    fun `an interval under the WorkManager minimum is raised to it`() {
        val action = SchedulePlanMapping.of(SchedulePlan(enabled = true, repeatMinutes = 5, requiresUnmetered = false))

        assertEquals(register(15), action)
    }

    @Test
    fun `the smallest interval offered is far above the WorkManager minimum`() {
        val smallest = (actionFor(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 1)) as ScheduleAction.Register).spec

        assertEquals(60L, smallest.repeatMinutes)
        assertEquals(15L, SchedulePlanMapping.MIN_REPEAT_MINUTES)
    }
}
