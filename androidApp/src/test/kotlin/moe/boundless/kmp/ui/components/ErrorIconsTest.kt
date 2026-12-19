package moe.boundless.kmp.ui.components

import moe.boundless.core.common.ErrorKind
import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorIconsTest {
    @Test
    fun `every kind of error has an icon of its own`() {
        val names = ErrorKind.entries.map { it.icon().name }
        assertEquals(ErrorKind.entries.size, names.toSet().size, "icons: $names")
    }

    @Test
    fun `the kinds people meet most get the icons they expect`() {
        assertEquals("Outlined.WifiOff", ErrorKind.Network.icon().name)
        assertEquals("Outlined.CloudOff", ErrorKind.Http.icon().name)
        assertEquals("Outlined.Block", ErrorKind.Blocked.icon().name)
        assertEquals("Outlined.Security", ErrorKind.Challenge.icon().name)
        assertEquals("Outlined.SearchOff", ErrorKind.NotFound.icon().name)
        assertEquals("Outlined.Storage", ErrorKind.Storage.icon().name)
    }
}
