package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals

class NetworkAssumptionTest {
    @Test
    fun `no connection reads as unknown when the device is treated as online`() {
        assertEquals(NetworkClass.Other, NetworkClass.None.assuming(true))
    }

    @Test
    fun `no connection stays no connection otherwise`() {
        assertEquals(NetworkClass.None, NetworkClass.None.assuming(false))
    }

    @Test
    fun `a known link is never changed`() {
        for (network in NetworkClass.entries.filter { it != NetworkClass.None }) {
            assertEquals(network, network.assuming(true))
            assertEquals(network, network.assuming(false))
        }
    }

    @Test
    fun `an unknown link passes every gate so a device treated as online is never held back`() {
        val unknown = NetworkClass.None.assuming(true)
        for (gate in listOf(NetworkGate.Always, NetworkGate.WifiOnly)) {
            assertEquals(true, NetworkPolicy.allows(gate, unknown))
        }
    }
}
