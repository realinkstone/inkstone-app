package moe.boundless.kmp.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.kmp.R
import moe.boundless.kmp.library.home.filterLabelRes
import moe.boundless.kmp.library.home.labelRes
import moe.boundless.kmp.library.home.nameRes
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_library.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class LibraryStringsTest {
    private val file = File("src/main/res/values/strings_library.xml")

    private val root by lazy {
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(file)
            .documentElement
    }

    private fun elements(tag: String): List<Element> {
        val nodes = root.getElementsByTagName(tag)
        return List(nodes.length) { nodes.item(it) as Element }
    }

    private fun names(): List<String> = (elements("string") + elements("plurals")).map { it.getAttribute("name") }

    private fun text(name: String): String = elements("string").first { it.getAttribute("name") == name }.textContent

    private fun pluralItems(name: String): Map<String, String> {
        val plurals = elements("plurals").first { it.getAttribute("name") == name }
        val items = plurals.getElementsByTagName("item")
        return List(items.length) { items.item(it) as Element }.associate { it.getAttribute("quantity") to it.textContent }
    }

    /** The resource name of a string id, found in the generated R class. */
    private fun nameOf(id: Int): String =
        R.string::class.java.fields
            .first { it.getInt(null) == id }
            .name

    @Test
    fun `every resource name carries the library prefix`() {
        val names = names()
        assertTrue(names.isNotEmpty())
        assertTrue(names.all { it.startsWith("library_") }, "names without the prefix: ${names.filterNot { it.startsWith("library_") }}")
    }

    @Test
    fun `no resource name is defined twice`() {
        val names = names()
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        val text = file.readText()
        assertFalse(text.contains(Char(0x2014)), "an em dash")
        assertFalse(text.contains(Char(0x2013)), "an en dash")
        assertFalse(text.contains("-" + "-"), "two hyphens")
    }

    @Test
    fun `one title is singular and the rest are plural`() {
        val items = pluralItems("library_header_titles")
        assertEquals("%d title", items["one"])
        assertEquals("%d titles", items["other"])
    }

    @Test
    fun `the narrowed header puts the shown count first`() {
        assertEquals("%1\$s of %2\$d", text("library_header_narrowed"))
    }

    @Test
    fun `the percent readouts escape the percent sign`() {
        assertEquals("%1\$d%%", text("library_readout_percent_read"))
        assertEquals("%1\$d%% left", text("library_readout_percent_left"))
    }

    @Test
    fun `the empty states say what design section 13 says`() {
        assertEquals("Save a title from Browse.", text("library_empty_no_titles"))
        assertEquals("Nothing in this category yet.", text("library_empty_tab"))
        assertEquals("No titles match your filters.", text("library_empty_no_matches"))
        assertEquals("Every saved title is hidden by your content settings.", text("library_empty_all_hidden"))
    }

    @Test
    fun `the quoted search sentence takes the search as its one argument`() {
        // The file escapes the quotes for aapt with a backslash; the reader sees plain quotes.
        assertEquals("Nothing in your library matches \"%1\$s\".", text("library_empty_no_matches_search").replace("\\\"", "\""))
    }

    @Test
    fun `the interval caption is singular for one hour`() {
        val items = pluralItems("library_updates_interval_caption")
        assertEquals("At most once an hour", items["one"])
        assertEquals("At most once every %d hours", items["other"])
    }

    @Test
    fun `every label the screens map from an enum is defined in the file`() {
        val ids =
            buildList {
                LibraryProgressFilter.entries.forEach { add(it.labelRes()) }
                LibrarySortKey.entries.forEach { add(it.labelRes()) }
                CategorySortMode.entries.forEach { add(it.labelRes()) }
                LibraryDisplayMode.entries.forEach { add(it.labelRes()) }
                LibraryGridDensity.entries.forEach { add(it.labelRes()) }
                LibraryProgressReadout.entries.forEach { add(it.nameRes()) }
                MangaStatus.entries.forEach { add(it.filterLabelRes()) }
                LibraryContentType.entries.forEach { add(it.labelRes()) }
            }
        val defined = names().toSet()
        val missing = ids.map { nameOf(it) }.filterNot { it in defined }
        assertTrue(missing.isEmpty(), "labels that are not in strings_library.xml: $missing")
    }
}
