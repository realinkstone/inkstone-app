package moe.boundless.core.model.backup

import moe.boundless.core.model.library.SchedulePlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val HOUR = 3_600_000L

/** Ports of `backup_schedule_store_test.dart`, with the boundary and clock cases the design adds. */
class BackupScheduleTest {
    private fun on(
        hours: Int = 24,
        last: Long? = null,
    ) = BackupScheduleSettings(enabled = true, intervalHours = hours, lastAtEpochMillis = last)

    @Test
    fun `the defaults are the Flutter ones`() {
        val settings = BackupScheduleSettings()

        assertFalse(settings.enabled)
        assertEquals(24, settings.intervalHours)
        assertEquals(5, settings.keepCount)
        assertTrue(settings.safetySnapshot)
        assertNull(settings.lastAtEpochMillis)
    }

    @Test
    fun `the offered lists are the ones the page shows`() {
        assertEquals(listOf(6, 12, 24, 48, 72, 168, 720), BackupScheduleSettings.OFFERED_INTERVAL_HOURS)
        assertEquals(listOf(3, 5, 10, 20, 30, 0), BackupScheduleSettings.OFFERED_KEEP_COUNTS)
        assertEquals(BackupScheduleSettings.OFFERED_INTERVAL_HOURS, BackupScheduleSettings().intervalChoices())
        assertEquals(BackupScheduleSettings.OFFERED_KEEP_COUNTS, BackupScheduleSettings().keepChoices())
    }

    @Test
    fun `a stored value outside the offered lists stays selectable`() {
        assertEquals(listOf(6, 12, 24, 36, 48, 72, 168, 720), BackupScheduleSettings(intervalHours = 36).intervalChoices())
        assertEquals(listOf(3, 5, 7, 10, 20, 30, 0), BackupScheduleSettings(keepCount = 7).keepChoices())
        assertEquals(listOf(3, 5, 10, 20, 30, 50, 0), BackupScheduleSettings(keepCount = 50).keepChoices())
    }

    @Test
    fun `unlimited and a nonsense stored value add nothing to the lists`() {
        assertEquals(BackupScheduleSettings.OFFERED_KEEP_COUNTS, BackupScheduleSettings(keepCount = 0).keepChoices())
        assertEquals(BackupScheduleSettings.OFFERED_KEEP_COUNTS, BackupScheduleSettings(keepCount = -3).keepChoices())
        assertEquals(BackupScheduleSettings.OFFERED_INTERVAL_HOURS, BackupScheduleSettings(intervalHours = 0).intervalChoices())
    }

    @Test
    fun `nothing is due while automatic backup is off`() {
        assertFalse(BackupSchedule.isDue(BackupScheduleSettings(enabled = false, lastAtEpochMillis = null), 1_000 * HOUR))
        assertFalse(BackupSchedule.isDue(BackupScheduleSettings(enabled = false, lastAtEpochMillis = 1L), 1_000 * HOUR))
    }

    @Test
    fun `a backup is due when none ever ran`() {
        assertTrue(BackupSchedule.isDue(on(), 5 * HOUR))
    }

    @Test
    fun `isDue honours the 6 hour and monthly intervals`() {
        val now = 10_000 * HOUR

        assertTrue(BackupSchedule.isDue(on(hours = 6, last = now - 7 * HOUR), now))
        assertFalse(BackupSchedule.isDue(on(hours = 6, last = now - 5 * HOUR), now))
        assertFalse(BackupSchedule.isDue(on(hours = 720, last = now - 29 * 24 * HOUR), now))
        assertTrue(BackupSchedule.isDue(on(hours = 720, last = now - 31 * 24 * HOUR), now))
    }

    @Test
    fun `isDue switches exactly at the interval`() {
        val now = 10_000 * HOUR

        assertFalse(BackupSchedule.isDue(on(hours = 24, last = now - 24 * HOUR + 1), now))
        assertTrue(BackupSchedule.isDue(on(hours = 24, last = now - 24 * HOUR), now))
        assertTrue(BackupSchedule.isDue(on(hours = 24, last = now - 24 * HOUR - 1), now))
    }

    @Test
    fun `a last backup dated in the future does not block one`() {
        val now = 10_000 * HOUR

        assertTrue(BackupSchedule.isDue(on(hours = 24, last = now + 1), now))
        assertTrue(BackupSchedule.isDue(on(hours = 24, last = now + 500 * HOUR), now))
    }

    @Test
    fun `an interval below one hour counts as one hour`() {
        val now = 10_000 * HOUR

        assertFalse(BackupSchedule.isDue(on(hours = 0, last = now - HOUR + 1), now))
        assertTrue(BackupSchedule.isDue(on(hours = -4, last = now - HOUR), now))
    }

    @Test
    fun `the plan is the interval in minutes with no constraint`() {
        assertEquals(
            SchedulePlan(enabled = true, repeatMinutes = 360L, requiresUnmetered = false),
            BackupSchedule.plan(on(hours = 6)),
        )
        assertEquals(
            SchedulePlan(enabled = false, repeatMinutes = 1_440L, requiresUnmetered = false),
            BackupSchedule.plan(BackupScheduleSettings()),
        )
        assertEquals(60L, BackupSchedule.plan(on(hours = 0)).repeatMinutes)
        assertEquals(720L * 60L, BackupSchedule.plan(on(hours = 720)).repeatMinutes)
    }
}
