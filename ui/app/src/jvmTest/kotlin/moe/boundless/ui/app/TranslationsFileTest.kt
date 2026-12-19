package moe.boundless.ui.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Each language folder carries every string of the English one, with the same arguments, so no page falls back or breaks a format. */
class TranslationsFileTest {
    private val root = File("src/commonMain/composeResources")

    private val folders: List<File> = root.listFiles { file -> file.isDirectory && file.name.startsWith("values-") }!!.sortedBy { it.name }

    private fun read(folder: File): Map<String, String> =
        folder
            .listFiles { file -> file.extension == "xml" }!!
            .flatMap { file ->
                val text = file.readText()
                Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(text).map { it.groupValues[1] to it.groupValues[2] }.toList() +
                    Regex("""<plurals name="([^"]+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(text).flatMap { block ->
                        Regex("""<item quantity="([^"]+)">([^<]*)</item>""").findAll(block.groupValues[2]).map {
                            "${block.groupValues[1]}#${it.groupValues[1]}" to it.groupValues[2]
                        }
                    }
            }.toMap()

    private val english = read(File(root, "values"))

    private fun arguments(value: String): List<String> =
        Regex("""%\d+\$[sd]""")
            .findAll(value)
            .map { it.value }
            .sorted()
            .toList()

    @Test
    fun `the six languages are there`() {
        assertEquals(
            listOf("values-es", "values-fr", "values-id", "values-in", "values-pt-rBR", "values-ru", "values-tr"),
            folders.map { it.name },
        )
    }

    @Test
    fun `every language has every string and every plural with an other`() {
        val strings = english.keys.filterNot { '#' in it }.toSet()
        val plurals =
            english.keys
                .filter { '#' in it }
                .map { it.substringBefore('#') }
                .toSet()
        folders.forEach { folder ->
            val values = read(folder)
            assertEquals(strings, values.keys.filterNot { '#' in it }.toSet(), "strings of ${folder.name}")
            val other =
                values.keys
                    .filter { it.endsWith("#other") }
                    .map { it.substringBefore('#') }
                    .toSet()
            assertEquals(plurals, other, "plurals of ${folder.name}")
        }
    }

    @Test
    fun `every string keeps the arguments of the english`() {
        folders.forEach { folder ->
            val wrong =
                read(folder).filter { (name, value) ->
                    '#' !in name && arguments(value) != arguments(english.getValue(name))
                }
            assertTrue(wrong.isEmpty(), "${folder.name}: ${wrong.keys}")
        }
    }

    @Test
    fun `no translation has a long dash`() {
        folders.forEach { folder ->
            val dashed = read(folder).filterValues { '—' in it || '–' in it }
            assertTrue(dashed.isEmpty(), "${folder.name}: ${dashed.keys}")
        }
    }
}
