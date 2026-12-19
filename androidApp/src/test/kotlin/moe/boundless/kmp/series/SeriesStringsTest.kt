package moe.boundless.kmp.series

import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.kmp.R
import moe.boundless.kmp.series.page.BulkMark
import moe.boundless.kmp.series.page.ChapterMenuAction
import moe.boundless.kmp.series.page.SeriesMenuAction
import moe.boundless.kmp.series.page.buttonCopy
import moe.boundless.kmp.series.page.heartModel
import moe.boundless.kmp.series.page.label
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_series.xml` as the file it is, because the plain JVM tests have no Android resources to load. */
class SeriesStringsTest {
    private val file = File("src/main/res/values/strings_series.xml")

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

    private fun stringName(id: Int): String =
        R.string::class.java.fields
            .first { it.getInt(null) == id }
            .name

    private fun pluralItems(name: String): Map<String, String> {
        val plurals = elements("plurals").first { it.getAttribute("name") == name }
        val items = plurals.getElementsByTagName("item")
        return List(items.length) { items.item(it) as Element }.associate { it.getAttribute("quantity") to it.textContent }
    }

    @Test
    fun `every resource name carries the series prefix`() {
        val names = names()
        assertTrue(names.isNotEmpty())
        assertTrue(names.all { it.startsWith("series_") }, "names without the prefix: ${names.filterNot { it.startsWith("series_") }}")
    }

    @Test
    fun `no resource name is defined twice`() {
        val names = names()
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `the count of chapters that match nothing is singular for one`() {
        val items = pluralItems("series_no_match_count")
        assertEquals("Showing 0 of %d chapter", items["one"])
        assertEquals("Showing 0 of %d chapters", items["other"])
    }

    @Test
    fun `the chapters header counts read as a count and a filtered count`() {
        val strings = elements("string").associate { it.getAttribute("name") to it.textContent }
        assertEquals("Chapters · %1\$d", strings["series_chapters_count"])
        assertEquals("Chapters · %1\$d of %2\$d", strings["series_chapters_count_filtered"])
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        val text = file.readText()
        assertFalse(text.contains(Char(0x2014)), "an em dash")
        assertFalse(text.contains(Char(0x2013)), "an en dash")
        assertFalse(text.contains("-" + "-"), "two hyphens")
    }

    @Test
    fun `the continue button says the percent with an escaped sign`() {
        assertEquals("Continue, %2\$d%% · %1\$s", text("series_continue_with_percent"))
        assertEquals("Continue · %1\$s", text("series_continue_with"))
        assertEquals("Start reading · %1\$s", text("series_start_with"))
    }

    @Test
    fun `the button title says the percent with an escaped sign`() {
        assertEquals("Continue, %1\$d%%", text("series_continue_title_percent"))
        assertEquals("Continue", text("series_continue_title"))
        assertEquals("Start reading", text("series_start_title"))
        assertEquals("Loading chapters", text("series_loading_chapters"))
    }

    @Test
    fun `the hero facts and tags read as the Flutter header does`() {
        assertEquals("%1\$d CH", text("series_facts_chapters"))
        assertEquals("+%1\$d more", text("series_tags_more"))
        assertEquals("Show less", text("series_tags_less"))
    }

    @Test
    fun `the chapter count is singular for one`() {
        val items = pluralItems("series_chapter_count")
        assertEquals("%d chapter", items["one"])
        assertEquals("%d chapters", items["other"])
    }

    @Test
    fun `the chapter bar says its percent with an escaped sign`() {
        assertEquals("%1\$d%% read", text("series_chapter_progress"))
    }

    @Test
    fun `the heart names the action a tap does`() {
        assertEquals("Add to library", text("series_heart_add"))
        assertEquals("Remove from library", text("series_heart_remove"))
    }

    @Test
    fun `the question sentences quote the saved label and the title`() {
        assertTrue(text("series_question_ambiguous").contains("%1\$s"))
        assertTrue(text("series_question_ambiguous").contains("%2\$s"))
        assertTrue(text("series_question_missing").contains("%1\$s"))
        assertTrue(text("series_question_missing").contains("%2\$s"))
        assertEquals("Which chapter?", text("series_question_title"))
    }

    @Test
    fun `every label the library part of the page maps is defined in the file`() {
        val ids =
            buildList {
                SeriesMenuAction.entries.forEach { add(it.labelRes) }
                BulkMark.entries.forEach {
                    add(it.titleRes)
                    add(it.messageRes)
                    add(it.confirmRes)
                }
                ChapterMenuAction.entries.forEach { add(it.labelRes) }
                add(heartModel(SeriesPhase.Ready, SeriesLibraryState(inLibrary = false)).descriptionRes)
                add(heartModel(SeriesPhase.Ready, SeriesLibraryState(inLibrary = true)).descriptionRes)
                add(heartModel(SeriesPhase.Ready, SeriesLibraryState(isBusy = true)).descriptionRes)
                add(ResumeAction("c1", "Chapter 1", isContinue = true).label().res)
                add(ResumeAction("c1", "Chapter 1", isContinue = true, progressFraction = 0.5).label().res)
                add(ResumeAction("c1", "Chapter 1", isContinue = false).label().res)
                add(ResumeAction("c1", "Chapter 1", isContinue = false).buttonCopy().titleRes)
                add(ResumeAction("c1", "Chapter 1", isContinue = true).buttonCopy().titleRes)
                add(ResumeAction("c1", "Chapter 1", isContinue = true, progressFraction = 0.5).buttonCopy().titleRes)
            }
        val defined = names().toSet()
        val missing = ids.map { stringName(it) }.filterNot { it in defined }
        assertTrue(missing.isEmpty(), "labels that are not in strings_series.xml: $missing")
    }

    @Test
    fun `the strings the views read directly are defined`() {
        val used =
            listOf(
                R.string.series_more,
                R.string.series_cancel,
                R.string.series_chapter_actions,
                R.string.series_chapter_progress,
                R.string.series_question_title,
                R.string.series_question_closest,
                R.string.series_loading_chapters,
                R.string.series_facts_chapters,
                R.string.series_tags_more,
                R.string.series_tags_less,
            )
        val defined = names().toSet()
        val missing = used.map { stringName(it) }.filterNot { it in defined }
        assertTrue(missing.isEmpty(), "strings that are not in strings_series.xml: $missing")
    }
}
