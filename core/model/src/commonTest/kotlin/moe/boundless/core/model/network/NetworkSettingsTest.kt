package moe.boundless.core.model.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class NetworkSettingsTest {
    @Test
    fun `Wi-Fi only is off by default`() {
        assertFalse(NetworkSettings().syncWifiOnly)
    }

    @Test
    fun `the refusal points at Settings and Network`() {
        assertEquals(
            "Sync only on Wi-Fi is on. Connect to Wi-Fi to sync, or turn it off in Settings > Network.",
            SYNC_WIFI_ONLY_MESSAGE,
        )
    }
}
