package moe.boundless.kmp.settings.appearance

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_appearance.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class AppearanceStringsTest {
    private val file = File("src/main/res/values/strings_appearance.xml")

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
    fun `every resource name carries the appearance prefix`() {
        assertTrue(strings.isNotEmpty())
        val stray = strings.keys.filterNot { it.startsWith("appearance_") }
        assertTrue(stray.isEmpty(), "names without the prefix: $stray")
    }

    @Test
    fun `no resource name is defined twice`() {
        val declared = Regex("<string name=\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] }.toList()
        assertEquals(declared.size, declared.toSet().size)
    }

    @Test
    fun `the page and its sections have the words of the Flutter screen`() {
        assertEquals("Appearance", strings["appearance_title"])
        assertEquals("Accent Color", strings["appearance_section_accent"])
        assertEquals("Dynamic Cover Accent", strings["appearance_dynamic_cover"])
        assertEquals("Display", strings["appearance_section_display"])
        assertEquals("UI Theme", strings["appearance_section_theme"])
        assertEquals("Interface", strings["appearance_section_interface"])
        assertEquals("Reduce Visual Effects", strings["appearance_reduce_effects"])
        assertEquals("Interface Font", strings["appearance_font"])
    }

    @Test
    fun `the four display words and the two themes are the segments`() {
        assertEquals("System", strings["appearance_display_system"])
        assertEquals("Light", strings["appearance_display_light"])
        assertEquals("Dark", strings["appearance_display_dark"])
        assertEquals("AMOLED", strings["appearance_display_amoled"])
        assertEquals("Normal", strings["appearance_theme_normal"])
        assertEquals("Liquid Glass", strings["appearance_theme_glass"])
        assertEquals("Default", strings["appearance_font_default"])
        assertEquals("System", strings["appearance_font_system"])
    }

    @Test
    fun `the theme notes are one line each and ask for no confirmation`() {
        val notes = strings.filterKeys { it.startsWith("appearance_theme_note_") }

        assertEquals(4, notes.size)
        assertTrue(notes.values.none { it.contains('\n') })
        assertFalse(strings.keys.any { it.contains("confirm") })
    }

    @Test
    fun `there are no strings for the controls this page leaves out`() {
        // The app icon picker and the interface text size are on this page now (the owner asked for them), so only the rest stay out.
        val left = listOf("ambient", "loading")

        assertTrue(strings.keys.none { name -> left.any { name.contains(it) } })
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        val dashes = strings.filterValues { text -> text.any { it.code == EM_DASH || it.code == EN_DASH } || text.contains("--") }

        assertTrue(dashes.isEmpty(), "texts with a dash: $dashes")
    }

    @Test
    fun `the choice description names the control then the segment`() {
        assertEquals("%1\$s, %2\$s", strings["appearance_choice_description"])
    }

    private companion object {
        const val EM_DASH = 0x2014
        const val EN_DASH = 0x2013
    }
}
