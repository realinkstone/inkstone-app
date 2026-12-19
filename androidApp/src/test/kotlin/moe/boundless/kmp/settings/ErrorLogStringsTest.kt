package moe.boundless.kmp.settings

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_errorlog.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class ErrorLogStringsTest {
    private val file = File("src/main/res/values/strings_errorlog.xml")
    private val root =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(file)
            .documentElement

    private val strings: Map<String, String> by lazy {
        val nodes = root.getElementsByTagName("string")
        List(nodes.length) { nodes.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
    }

    @Test
    fun `every resource name belongs to the page or its hub row`() {
        assertTrue(strings.isNotEmpty())
        val stray = strings.keys.filterNot { it.startsWith("errorlog_") || it.startsWith("settings_row_error_log") }
        assertTrue(stray.isEmpty(), "names without a prefix: $stray")
    }

    @Test
    fun `no sentence uses a dash as punctuation`() {
        val all = strings.values + root.getElementsByTagName("item").let { nodes -> List(nodes.length) { nodes.item(it).textContent } }
        for (text in all) assertFalse(text.contains('—') || text.contains('–') || text.contains("--"), text)
    }

    @Test
    fun `the summary has a form for one entry and for many and says how long they are kept`() {
        val items = root.getElementsByTagName("item")
        val forms = List(items.length) { items.item(it) as Element }.associate { it.getAttribute("quantity") to it.textContent }
        assertEquals(setOf("one", "other"), forms.keys)
        for (text in forms.values) assertTrue(text.contains("%1\$d") && text.contains("%2\$d"), text)
    }

    @Test
    fun `the source tag names the source and the note says it is not the app`() {
        assertTrue(strings.getValue("errorlog_source_tag").contains("%1\$s"))
        assertTrue(strings.getValue("errorlog_source_note").contains("not from Reader"))
    }

    @Test
    fun `the clear question says it cannot be undone`() {
        assertEquals("Clear Error Log?", strings["errorlog_confirm_title"])
        assertTrue(strings.getValue("errorlog_confirm_body").contains("cannot be undone"))
    }
}
