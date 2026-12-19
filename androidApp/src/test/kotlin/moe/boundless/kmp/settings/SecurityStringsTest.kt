package moe.boundless.kmp.settings

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_security.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class SecurityStringsTest {
    private val file = File("src/main/res/values/strings_security.xml")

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
    fun `every resource name carries a lock prefix`() {
        assertTrue(strings.isNotEmpty())
        val stray =
            strings.keys.filterNot {
                it.startsWith("pin_") || it.startsWith("lock_") || it.startsWith("applock_") ||
                    it.startsWith("parental_") ||
                    it.startsWith("safety_") ||
                    it.startsWith("incognito_")
            }
        assertTrue(stray.isEmpty(), "names without a prefix: $stray")
    }

    @Test
    fun `no resource name is defined twice`() {
        val declared = Regex("<string name=\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] }.toList()
        assertEquals(declared.size, declared.toSet().size)
    }

    @Test
    fun `no sentence uses a dash as punctuation`() {
        for ((name, text) in strings) {
            assertFalse(text.contains('—') || text.contains('–') || text.contains("--"), name)
        }
    }

    @Test
    fun `the App Lock page has its titles`() {
        assertEquals("App Lock", strings["applock_title"])
        assertEquals("Hide in App Switcher", strings["applock_hide_switcher"])
    }

    @Test
    fun `a message that names the biometric keeps its placeholder`() {
        assertTrue(strings.getValue("applock_main_note").contains("%1\$s"))
    }
}
