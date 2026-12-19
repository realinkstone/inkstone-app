package moe.boundless.kmp.reader.platform

import moe.boundless.core.model.reader.NetworkClass
import kotlin.test.Test
import kotlin.test.assertEquals

class NetworkClassMappingTest {
    private fun classOf(
        connected: Boolean = true,
        wifi: Boolean = false,
        ethernet: Boolean = false,
        cellular: Boolean = false,
    ) = NetworkClassMapping.of(NetworkFacts(connected, wifi, ethernet, cellular))

    @Test
    fun `no internet is offline`() {
        assertEquals(NetworkClass.None, classOf(connected = false))
        assertEquals(NetworkClass.None, classOf(connected = false, wifi = true))
    }

    @Test
    fun `each transport maps to its class`() {
        assertEquals(NetworkClass.Wifi, classOf(wifi = true))
        assertEquals(NetworkClass.Ethernet, classOf(ethernet = true))
        assertEquals(NetworkClass.Cellular, classOf(cellular = true))
    }

    @Test
    fun `wifi wins over the others and ethernet over cellular`() {
        assertEquals(NetworkClass.Wifi, classOf(wifi = true, cellular = true))
        assertEquals(NetworkClass.Ethernet, classOf(ethernet = true, cellular = true))
    }

    @Test
    fun `a link of no known transport such as a bare VPN is other so it never blocks`() {
        assertEquals(NetworkClass.Other, classOf())
    }
}
