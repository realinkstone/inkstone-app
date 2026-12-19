package moe.boundless.core.model.library

import moe.boundless.core.model.reader.NetworkClass
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflineStartTest {
    private fun start(
        enabled: Boolean = true,
        chipsShown: Boolean = true,
        alreadyPicked: Boolean = false,
        anyDownloaded: Boolean = true,
        network: NetworkClass = NetworkClass.None,
    ) = OfflineStart.shouldPreselectDownloaded(enabled, chipsShown, alreadyPicked, anyDownloaded, network)

    @Test
    fun `it starts on Downloaded only offline with something downloaded and nothing picked`() {
        assertTrue(start())
    }

    @Test
    fun `any one condition missing keeps the list as it is`() {
        assertFalse(start(enabled = false))
        assertFalse(start(chipsShown = false))
        assertFalse(start(alreadyPicked = true))
        assertFalse(start(anyDownloaded = false))
    }

    @Test
    fun `any connection at all is online whether it is known or not`() {
        for (network in NetworkClass.entries.filter { it != NetworkClass.None }) assertFalse(start(network = network), network.name)
    }
}
