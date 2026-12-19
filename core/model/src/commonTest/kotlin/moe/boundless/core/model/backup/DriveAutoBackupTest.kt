package moe.boundless.core.model.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DriveAutoBackupTest {
    private val minute = 60_000L
    private val now = 1_800_000_000_000L

    private fun settings(
        every: DriveBackupEvery,
        agoMinutes: Long?,
        enabled: Boolean = true,
    ) = DriveAutoBackupSettings(enabled, every, agoMinutes?.let { now - it * minute })

    @Test
    fun `nothing is due while it is off`() {
        assertFalse(settings(DriveBackupEvery.HalfHour, agoMinutes = null, enabled = false).isDue(now, opening = true))
    }

    @Test
    fun `the first backup is due at once`() {
        assertTrue(settings(DriveBackupEvery.Week, agoMinutes = null).isDue(now, opening = false))
    }

    @Test
    fun `a timed backup is due once its time has passed`() {
        assertFalse(settings(DriveBackupEvery.HalfHour, agoMinutes = 29).isDue(now, opening = false))
        assertTrue(settings(DriveBackupEvery.HalfHour, agoMinutes = 30).isDue(now, opening = false))
        assertFalse(settings(DriveBackupEvery.Hour, agoMinutes = 59).isDue(now, opening = true))
        assertTrue(settings(DriveBackupEvery.Day, agoMinutes = 1440).isDue(now, opening = false))
    }

    @Test
    fun `every app open goes on an opening only and not twice within five minutes`() {
        assertTrue(settings(DriveBackupEvery.AppOpen, agoMinutes = 6).isDue(now, opening = true))
        assertFalse(settings(DriveBackupEvery.AppOpen, agoMinutes = 600).isDue(now, opening = false))
        assertFalse(settings(DriveBackupEvery.AppOpen, agoMinutes = 2).isDue(now, opening = true))
    }

    @Test
    fun `a last backup dated in the future is due`() {
        assertTrue(settings(DriveBackupEvery.Week, agoMinutes = -60).isDue(now, opening = false))
    }

    @Test
    fun `the choice is stored by name and an unknown name is daily`() {
        assertEquals(DriveBackupEvery.HalfHour, DriveBackupEvery.ofStoredName("HalfHour"))
        assertEquals(DriveBackupEvery.Day, DriveBackupEvery.ofStoredName("nonsense"))
        assertEquals(DriveBackupEvery.Day, DriveBackupEvery.ofStoredName(null))
    }
}
