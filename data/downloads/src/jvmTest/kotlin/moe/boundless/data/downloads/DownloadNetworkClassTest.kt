package moe.boundless.data.downloads

import moe.boundless.core.model.reader.NetworkClass
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the download queue reads from a pushed link: offline is told apart from unknown, so a retry waits for the link. */
class DownloadNetworkClassTest {
    @Test
    fun `a path that carries traffic keeps its class`() {
        assertEquals(NetworkClass.Wifi, downloadNetworkClass(NetworkClass.Wifi, reachable = true, assumeOnline = false))
        assertEquals(NetworkClass.Cellular, downloadNetworkClass(NetworkClass.Cellular, reachable = true, assumeOnline = false))
        assertEquals(NetworkClass.Other, downloadNetworkClass(NetworkClass.Other, reachable = true, assumeOnline = false))
    }

    @Test
    fun `a path that carries nothing is no connection`() {
        assertEquals(NetworkClass.None, downloadNetworkClass(NetworkClass.Other, reachable = false, assumeOnline = false))
        assertEquals(NetworkClass.None, downloadNetworkClass(NetworkClass.Wifi, reachable = false, assumeOnline = false))
    }

    @Test
    fun `treating the device as online keeps the class as it came`() {
        assertEquals(NetworkClass.Other, downloadNetworkClass(NetworkClass.Other, reachable = false, assumeOnline = true))
        assertEquals(NetworkClass.Cellular, downloadNetworkClass(NetworkClass.Cellular, reachable = false, assumeOnline = true))
    }

    @Test
    fun `a wired or unknown link is not offline`() {
        // Apple pushes no Wi-Fi and no cellular for a wired path, which is reachable: the queue must keep trying on it.
        assertEquals(NetworkClass.Other, downloadNetworkClass(NetworkClass.Other, reachable = true, assumeOnline = false))
    }
}
