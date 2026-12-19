package moe.boundless.ui.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Compose resources format a string the same way on every platform, so a value that breaks one breaks the build or a screen. */
class StringsFileTest {
    private val text: String = File("src/commonMain/composeResources/values/strings.xml").readText()

    private val names: List<String> =
        Regex("""<(?:string|plurals) name="([^"]+)"""").findAll(text).map { it.groupValues[1] }.toList()

    private val pluralBlocks: List<MatchResult> =
        Regex("""<plurals name="([^"]+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(text).toList()

    private val values: List<Pair<String, String>> =
        Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(text).map { it.groupValues[1] to it.groupValues[2] }.toList() +
            pluralBlocks.flatMap { block ->
                Regex("""<item quantity="[^"]+">([^<]*)</item>""")
                    .findAll(block.groupValues[2])
                    .map { block.groupValues[1] to it.groupValues[1] }
                    .toList()
            }

    @Test
    fun `no string file of the pages has a straight quote`() {
        // Compose resources keep a quote escape as typed: "sources\' lists" showed on screen. Use typographic quotes.
        val files = File("src/commonMain/composeResources").walkTopDown().filter { it.extension == "xml" }.toList()
        assertTrue(files.size > 20, "found ${files.size} files")
        val stray =
            files.flatMap { file ->
                Regex("""<(?:string name="([^"]+)"|item[^>]*)>([^<]*)<""")
                    .findAll(file.readText())
                    .filter { m -> "'" in m.groupValues[2] || "\"" in m.groupValues[2] || "\\'" in m.groupValues[2] }
                    .map { "${file.name}: ${it.groupValues[1]}" }
                    .toList()
            }
        assertTrue(stray.isEmpty(), "values with a straight quote: $stray")
    }

    @Test
    fun `the file is read and has strings`() {
        assertTrue(names.size > 100, "found ${names.size} names")
        assertTrue(values.size >= names.size, "found ${values.size} values for ${names.size} names")
    }

    @Test
    fun `no name is used twice`() {
        val repeated = names.groupBy { it }.filterValues { it.size > 1 }.keys
        assertTrue(repeated.isEmpty(), "names used twice: $repeated")
    }

    @Test
    fun `no value has an apostrophe or a double quote or a doubled percent`() {
        val stray = values.filter { (_, value) -> "'" in value || "\"" in value || "%%" in value }.map { it.first }
        assertTrue(stray.isEmpty(), "values with a character the formatters read differently: $stray")
    }

    @Test
    fun `every percent in a value starts a numbered string or number`() {
        val loose = values.filter { (_, value) -> Regex("""%(?!\d\$[sd])""").containsMatchIn(value) }.map { it.first }
        assertTrue(loose.isEmpty(), "values with an argument that is not numbered: $loose")
    }

    @Test
    fun `no value has a long dash`() {
        val dashed = values.filter { (_, value) -> "\u2014" in value || "\u2013" in value || "--" in value }.map { it.first }
        assertTrue(dashed.isEmpty(), "values with a long dash: $dashed")
    }

    @Test
    fun `every plural has a one and an other`() {
        assertTrue(pluralBlocks.isNotEmpty())
        for (plural in pluralBlocks) {
            val quantities = Regex("""quantity="([^"]+)"""").findAll(plural.groupValues[2]).map { it.groupValues[1] }.toSet()
            assertEquals(setOf("one", "other"), quantities, "plural ${plural.groupValues[1]}")
        }
    }
}
