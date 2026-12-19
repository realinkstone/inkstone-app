package moe.boundless.desktop.platform

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import org.junit.Assume.assumeTrue
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class MapRegistry : ProtocolRegistry {
    val values = linkedMapOf<Pair<String, String>, String>()
    var writes = 0
    var refuse = false

    override fun read(
        path: String,
        name: String,
    ): String? = values[path to name]

    override fun write(
        path: String,
        name: String,
        value: String,
    ) {
        if (refuse) throw IllegalStateException("Access is denied.")
        writes++
        values[path to name] = value
    }
}

class ProtocolRegistrationTest {
    private val launcher = "C:\\Users\\reader\\AppData\\Local\\Boundless\\Boundless.exe"
    private val command = "\"$launcher\" \"%1\""

    @Test
    fun `the launcher of the install is registered as the handler of inkstone links`() {
        val registry = MapRegistry()

        val outcome = ProtocolRegistration(registry).ensure(launcher)

        assertEquals(ProtocolOutcome.Registered, outcome)
        assertEquals(command, registry.values["Software\\Classes\\inkstone\\shell\\open\\command" to ""])
        assertEquals("URL:Inkstone", registry.values["Software\\Classes\\inkstone" to ""])
        assertEquals("", registry.values["Software\\Classes\\inkstone" to "URL Protocol"])
        assertEquals("\"$launcher\",0", registry.values["Software\\Classes\\inkstone\\DefaultIcon" to ""])
    }

    @Test
    fun `a second run writes nothing`() {
        val registry = MapRegistry()
        val registration = ProtocolRegistration(registry)
        registration.ensure(launcher)
        val written = registry.writes

        assertEquals(ProtocolOutcome.AlreadyRegistered, registration.ensure(launcher))
        assertEquals(written, registry.writes)
    }

    @Test
    fun `an install that moved repairs the command`() {
        val registry = MapRegistry()
        val registration = ProtocolRegistration(registry)
        registration.ensure(launcher)
        val moved = "D:\\Apps\\Boundless\\Boundless.exe"

        assertEquals(ProtocolOutcome.Registered, registration.ensure(moved))
        assertEquals("\"$moved\" \"%1\"", registry.values["Software\\Classes\\inkstone\\shell\\open\\command" to ""])
    }

    @Test
    fun `a run from the sources registers nothing`() {
        val registry = MapRegistry()

        assertEquals(ProtocolOutcome.Skipped, ProtocolRegistration(registry).ensure(null))
        assertEquals(ProtocolOutcome.Skipped, ProtocolRegistration(registry).ensure("C:\\Program Files\\Java\\jdk-17\\bin\\java.exe"))
        assertTrue(registry.values.isEmpty())
    }

    @Test
    fun `a registry that refuses the write is reported and does not throw`() {
        val registry = MapRegistry().apply { refuse = true }

        assertEquals(ProtocolOutcome.Failed, ProtocolRegistration(registry).ensure(launcher))
    }

    @Test
    fun `the launcher is found from the path jpackage hands the app`() {
        assertEquals(launcher, ProtocolRegistration.currentLauncher(mapOf("jpackage.app-path" to launcher)))
        assertNull(ProtocolRegistration.currentLauncher(mapOf("jpackage.app-path" to null)))
        assertNull(ProtocolRegistration.currentLauncher(mapOf("jpackage.app-path" to " ")))
        assertTrue(ProtocolRegistration.isInstalledLauncher("c:\\x\\BOUNDLESS.EXE"))
        assertTrue(ProtocolRegistration.isInstalledLauncher("c:\\x\\Reader.exe"))
        assertFalse(ProtocolRegistration.isInstalledLauncher("c:\\x\\javaw.exe"))
    }

    @Test
    fun `the real registry of Windows takes the scheme, keeps it and gives it up`() {
        assumeTrue(HostOs.current == HostOs.Windows)
        // A scheme of its own under the user's hive, so the machine's inkstone entry is never touched.
        val scheme = "boundless-test-" + UUID.randomUUID().toString().take(8)
        val registration = ProtocolRegistration(CurrentUserRegistry, scheme)
        try {
            assertEquals(ProtocolOutcome.Registered, registration.ensure(launcher))
            assertEquals(command, CurrentUserRegistry.read("Software\\Classes\\$scheme\\shell\\open\\command", ""))
            assertEquals("", CurrentUserRegistry.read("Software\\Classes\\$scheme", "URL Protocol"))
            assertEquals(ProtocolOutcome.AlreadyRegistered, registration.ensure(launcher))
        } finally {
            // The deepest key goes first, because the registry refuses to delete a key that still has keys under it.
            listOf("shell\\open\\command", "shell\\open", "shell", "DefaultIcon", "")
                .map { if (it.isEmpty()) "Software\\Classes\\$scheme" else "Software\\Classes\\$scheme\\$it" }
                .forEach { runCatching { Advapi32Util.registryDeleteKey(WinReg.HKEY_CURRENT_USER, it) } }
        }
    }
}
