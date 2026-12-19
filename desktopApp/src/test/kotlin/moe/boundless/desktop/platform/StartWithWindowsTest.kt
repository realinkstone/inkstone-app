package moe.boundless.desktop.platform

import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeRunRegistry : RunRegistry {
    val values = mutableMapOf<String, String>()

    override fun read(name: String) = values[name]

    override fun write(
        name: String,
        value: String,
    ) {
        values[name] = value
    }

    override fun delete(name: String) {
        values.remove(name)
    }
}

class StartWithWindowsTest {
    private val launcher = Path.of("C:/Users/reader/AppData/Local/Boundless/Boundless.exe")

    @Test
    fun `turning it on writes the quoted launcher with the minimized switch and turning it off removes it`() {
        val registry = FakeRunRegistry()
        val start = StartWithWindows(registry, launcher)
        assertFalse(start.isOn())

        assertTrue(start.set(true))

        assertTrue(start.isOn())
        assertEquals("\"$launcher\" --minimized", registry.values["Boundless"])
        assertTrue(start.set(false))
        assertFalse(start.isOn())
        assertNull(registry.values["Boundless"])
    }

    @Test
    fun `a copy run from the sources has no launcher and cannot start with windows`() {
        val registry = FakeRunRegistry()
        val start = StartWithWindows(registry, null)

        assertFalse(start.available)
        assertFalse(start.set(true))
        assertFalse(start.isOn())
        assertTrue(registry.values.isEmpty())
    }

    @Test
    fun `a value that names another install does not count as on`() {
        val registry = FakeRunRegistry().apply { values["Boundless"] = "\"D:/Other/Boundless.exe\"" }

        assertFalse(StartWithWindows(registry, launcher).isOn())
    }

    @Test
    fun `an entry of the old Boundless launcher that is gone is pointed at the new launcher`() {
        val registry = FakeRunRegistry().apply { values["Boundless"] = "\"Z:/gone/Boundless/Boundless.exe\" --minimized" }

        StartWithWindows(registry, launcher).repointStale()

        assertEquals("\"$launcher\" --minimized", registry.values["Boundless"])
    }

    @Test
    fun `no entry stays no entry`() {
        val registry = FakeRunRegistry()

        StartWithWindows(registry, launcher).repointStale()

        assertTrue(registry.values.isEmpty())
    }
}
