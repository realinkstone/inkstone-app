package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports of the `launch sweep due` group of `library_update_sweep_test.dart` and the Wi-Fi Only cases of `category_opt_out_test.dart`. */
class UpdateScheduleTest {
    private val hour = 3_600_000L
    private val on = LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 12)

    private fun reason(
        trigger: UpdateTrigger,
        settings: LibraryUpdateSettings = on,
        conditions: DeviceConditions = DeviceConditions(),
        last: Long? = null,
        now: Long = 100 * hour,
    ) = UpdateSchedule.reasonNotToRun(trigger, settings, conditions, last, now)

    @Test
    fun `a launch check is due when nothing ever ran`() {
        assertTrue(UpdateSchedule.launchDue(null, 12, 5 * hour))
    }

    @Test
    fun `a launch check waits out the saved interval`() {
        assertFalse(UpdateSchedule.launchDue(lastCheckAtEpochMillis = 90 * hour, intervalHours = 12, nowEpochMillis = 100 * hour))
        assertTrue(UpdateSchedule.launchDue(lastCheckAtEpochMillis = 88 * hour, intervalHours = 12, nowEpochMillis = 100 * hour))
    }

    @Test
    fun `a last check dated in the future does not block a launch check`() {
        assertTrue(UpdateSchedule.launchDue(lastCheckAtEpochMillis = 200 * hour, intervalHours = 12, nowEpochMillis = 100 * hour))
    }

    @Test
    fun `the plan is the interval in minutes and follows the switches`() {
        val plan = UpdateSchedule.plan(LibraryUpdateSettings(autoCheckEnabled = true, checkIntervalHours = 6, unmeteredOnly = true))

        assertEquals(SchedulePlan(enabled = true, repeatMinutes = 360L, requiresUnmetered = true), plan)
        assertFalse(UpdateSchedule.plan(LibraryUpdateSettings()).enabled)
        assertEquals(60L, UpdateSchedule.plan(LibraryUpdateSettings(checkIntervalHours = 0)).repeatMinutes)
    }

    @Test
    fun `a manual check always runs`() {
        val worst = DeviceConditions(powerSaving = true, network = NetworkKind.None, metered = true)

        assertNull(reason(UpdateTrigger.Manual, LibraryUpdateSettings(wifiOnly = true), worst))
    }

    @Test
    fun `automatic checks that are off do nothing`() {
        assertEquals(NotRunReason.AutoCheckOff, reason(UpdateTrigger.Background, LibraryUpdateSettings()))
        assertEquals(NotRunReason.AutoCheckOff, reason(UpdateTrigger.Launch, LibraryUpdateSettings()))
    }

    @Test
    fun `power saving stops a background and a launch check`() {
        val saving = DeviceConditions(powerSaving = true)

        assertEquals(NotRunReason.PowerSaving, reason(UpdateTrigger.Background, conditions = saving))
        assertEquals(NotRunReason.PowerSaving, reason(UpdateTrigger.Launch, conditions = saving))
    }

    @Test
    fun `no connection stops an automatic check`() {
        assertEquals(NotRunReason.NoConnection, reason(UpdateTrigger.Background, conditions = DeviceConditions(network = NetworkKind.None)))
    }

    @Test
    fun `wifi only blocks cellular and passes wifi and ethernet`() {
        val wifiOnly = on.copy(wifiOnly = true)

        assertEquals(NotRunReason.WifiOnly, reason(UpdateTrigger.Background, wifiOnly, DeviceConditions(network = NetworkKind.Cellular)))
        assertNull(reason(UpdateTrigger.Background, wifiOnly, DeviceConditions(network = NetworkKind.Wifi, metered = true)))
    }

    @Test
    fun `unmetered only blocks a metered connection`() {
        val unmetered = on.copy(unmeteredOnly = true)

        assertEquals(NotRunReason.UnmeteredOnly, reason(UpdateTrigger.Background, unmetered, DeviceConditions(metered = true)))
        assertNull(reason(UpdateTrigger.Background, unmetered, DeviceConditions(metered = false)))
    }

    @Test
    fun `a launch check also needs to be due`() {
        assertEquals(NotRunReason.NotDue, reason(UpdateTrigger.Launch, last = 95 * hour))
        assertNull(reason(UpdateTrigger.Launch, last = 80 * hour))
        assertNull(reason(UpdateTrigger.Background, last = 95 * hour))
    }
}
