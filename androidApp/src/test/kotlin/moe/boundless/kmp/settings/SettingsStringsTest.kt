package moe.boundless.kmp.settings

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_settings.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class SettingsStringsTest {
    private val file = File("src/main/res/values/strings_settings.xml")

    private val strings: Map<String, String> by lazy {
        val root =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(file)
                .documentElement
        val nodes = root.getElementsByTagName("string")
        List(nodes.length) { nodes.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
    }

    @Test
    fun `every resource name carries the settings prefix`() {
        assertTrue(strings.isNotEmpty())
        val stray = strings.keys.filterNot { it.startsWith("settings_") }
        assertTrue(stray.isEmpty(), "names without the prefix: $stray")
    }

    @Test
    fun `no resource name is defined twice`() {
        val declared = Regex("<string name=\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] }.toList()
        assertEquals(declared.size, declared.toSet().size)
    }

    @Test
    fun `the floors give the reasons of the design`() {
        assertEquals("Sign in to change", strings["settings_mature_locked"])
        assertEquals("Restricted content is locked", strings["settings_restricted_locked"])
    }

    @Test
    fun `the three actions and the three ratings have their words`() {
        assertEquals("Show", strings["settings_action_show"])
        assertEquals("Blur", strings["settings_action_blur"])
        assertEquals("Hide", strings["settings_action_hide"])
        assertEquals("Unknown", strings["settings_rating_unknown"])
        assertEquals("Mature", strings["settings_rating_mature"])
        assertEquals("Restricted", strings["settings_rating_restricted"])
    }

    @Test
    fun `the sources actions have their words`() {
        assertEquals("Update sources on launch", strings["settings_auto_update"])
        assertEquals("Clear saved logins and browser data", strings["settings_clear_logins"])
        assertEquals("Show restricted sources in repositories", strings["settings_adult_sources"])
    }

    @Test
    fun `the hub groups and rows have their words`() {
        assertEquals("Library", strings["settings_group_library"])
        assertEquals("Sources", strings["settings_group_sources"])
        assertEquals("Library Updates", strings["settings_row_library_updates"])
        assertEquals("Navigation", strings["settings_row_navigation"])
        assertEquals("Sources", strings["settings_row_sources"])
        for (name in listOf("library_updates", "navigation", "sources")) {
            assertTrue(strings.getValue("settings_row_${name}_summary").isNotBlank(), name)
        }
    }

    @Test
    fun `the card of the source switches is not named like the Sources group`() {
        assertEquals("Source settings", strings["settings_sources_title"])
    }

    @Test
    fun `the choice description takes the rating then the action`() {
        assertEquals("%1\$s: %2\$s", strings["settings_choice_description"])
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        val text = file.readText()
        assertFalse(text.contains(Char(0x2014)), "an em dash")
        assertFalse(text.contains(Char(0x2013)), "an en dash")
        assertFalse(text.contains("-" + "-"), "two hyphens")
    }
}
