package moe.boundless.kmp.updates

import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NetworkKind
import moe.boundless.core.model.library.NotRunReason
import moe.boundless.core.model.library.UpdateSchedule
import moe.boundless.core.model.library.UpdateTrigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConditionsMappingTest {
    private fun conditions(
        powerSave: Boolean = false,
        hasInternet: Boolean = true,
        cellular: Boolean = false,
        wifiOrEthernet: Boolean = true,
        notMetered: Boolean = true,
    ): DeviceConditions = ConditionsMapping.of(powerSave, hasInternet, cellular, wifiOrEthernet, notMetered)

    @Test
    fun `battery saver is power saving`() {
        assertTrue(conditions(powerSave = true).powerSaving)
        assertFalse(conditions(powerSave = false).powerSaving)
    }

    @Test
    fun `no internet capability is no connection whatever the transport`() {
        assertEquals(NetworkKind.None, conditions(hasInternet = false).network)
        assertEquals(NetworkKind.None, conditions(hasInternet = false, cellular = true, wifiOrEthernet = false).network)
    }

    @Test
    fun `a cellular connection is cellular`() {
        assertEquals(NetworkKind.Cellular, conditions(cellular = true, wifiOrEthernet = false).network)
    }

    @Test
    fun `wifi and ethernet are both wifi`() {
        // The reader passes wifiOrEthernet for either transport, so the one flag covers both.
        assertEquals(NetworkKind.Wifi, conditions(cellular = false, wifiOrEthernet = true).network)
    }

    @Test
    fun `a connection on wifi and cellular is wifi`() {
        assertEquals(NetworkKind.Wifi, conditions(cellular = true, wifiOrEthernet = true).network)
    }

    @Test
    fun `a connection on another transport counts as wifi so it is never locked out`() {
        assertEquals(NetworkKind.Wifi, conditions(cellular = false, wifiOrEthernet = false).network)
    }

    @Test
    fun `a connection without the not metered capability is metered`() {
        assertTrue(conditions(notMetered = false).metered)
        assertFalse(conditions(notMetered = true).metered)
    }

    @Test
    fun `every fact lands in its own field`() {
        val result = conditions(powerSave = true, hasInternet = true, cellular = true, wifiOrEthernet = false, notMetered = false)

        assertEquals(DeviceConditions(powerSaving = true, network = NetworkKind.Cellular, metered = true), result)
    }

    @Test
    fun `wifi only refuses a cellular connection through the shared rule`() {
        val settings = LibraryUpdateSettings(autoCheckEnabled = true, wifiOnly = true)
        val cellular = conditions(cellular = true, wifiOrEthernet = false, notMetered = false)

        assertEquals(NotRunReason.WifiOnly, UpdateSchedule.reasonNotToRun(UpdateTrigger.Background, settings, cellular, null, 0L))
        assertEquals(null, UpdateSchedule.reasonNotToRun(UpdateTrigger.Background, settings, conditions(), null, 0L))
    }

    @Test
    fun `unmetered only refuses a metered wifi connection through the shared rule`() {
        val settings = LibraryUpdateSettings(autoCheckEnabled = true, unmeteredOnly = true)
        val metered = conditions(notMetered = false)

        assertEquals(NotRunReason.UnmeteredOnly, UpdateSchedule.reasonNotToRun(UpdateTrigger.Background, settings, metered, null, 0L))
    }
}
