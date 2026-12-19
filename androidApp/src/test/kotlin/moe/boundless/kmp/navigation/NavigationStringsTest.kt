package moe.boundless.kmp.navigation

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_navigation.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class NavigationStringsTest {
    private val file = File("src/main/res/values/strings_navigation.xml")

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
    fun `every resource name carries the nav prefix`() {
        assertTrue(strings.isNotEmpty())
        assertTrue(
            strings.keys.all { it.startsWith("nav_") },
            "names without the prefix: ${strings.keys.filterNot { it.startsWith("nav_") }}",
        )
    }

    @Test
    fun `no resource name is defined twice`() {
        val text = file.readText()
        val declared = Regex("<string name=\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(declared.size, declared.toSet().size)
    }

    @Test
    fun `the five tabs have their words`() {
        assertEquals("Library", strings["nav_library"])
        assertEquals("Browse", strings["nav_browse"])
        assertEquals("Search", strings["nav_search"])
        assertEquals("History", strings["nav_history"])
        assertEquals("More", strings["nav_more"])
    }

    @Test
    fun `Sources is no longer a tab`() {
        assertFalse(strings.containsKey("nav_sources"))
        assertFalse(strings.containsKey("nav_settings"))
    }

    @Test
    fun `the sidebar and the notices have their words`() {
        assertEquals("Show sidebar", strings["nav_show_sidebar"])
        assertEquals("Press back again to exit", strings["nav_press_back_again"])
        assertEquals("Sidebar hidden. Swipe in from the left edge or hold the tab bar.", strings["nav_sidebar_hidden"])
        assertEquals("Settings", strings["nav_sidebar_hidden_action"])
        assertTrue(strings.getValue("nav_pin_sidebar").isNotBlank())
        assertTrue(strings.getValue("nav_collapse_sidebar").isNotBlank())
        assertTrue(strings.getValue("nav_sidebar").isNotBlank())
    }

    @Test
    fun `the Continue Reading description takes the title then the chapter`() {
        assertEquals("Continue reading %1\$s, %2\$s", strings["nav_continue_reading"])
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        val text = file.readText()
        assertFalse(text.contains(Char(0x2014)), "an em dash")
        assertFalse(text.contains(Char(0x2013)), "an en dash")
        assertFalse(text.contains("-" + "-"), "two hyphens")
    }
}
