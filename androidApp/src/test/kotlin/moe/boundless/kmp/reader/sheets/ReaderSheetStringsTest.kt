package moe.boundless.kmp.reader.sheets

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The strings file must hold every name the sheets ask for, and nothing the sheets do not. */
class ReaderSheetStringsTest {
    private val xml: String = File("src/main/res/values/strings_reader_sheets.xml").readText()
    private val declared: List<String> = Regex("""<string name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toList()
    private val used: Set<String> =
        File("src/main/kotlin/moe/boundless/kmp/reader/sheets")
            .walkTopDown()
            .filter { it.extension == "kt" }
            .flatMap { file -> Regex("""R\.string\.(reader_sheets_\w+)""").findAll(file.readText()).map { it.groupValues[1] } }
            .toSet()

    @Test
    fun `every name is declared once`() {
        assertEquals(declared.size, declared.toSet().size)
    }

    @Test
    fun `every name the sheets use is declared`() {
        val missing = used - declared.toSet()
        assertTrue(missing.isEmpty(), "missing from the strings file: $missing")
    }

    @Test
    fun `every declared name is used`() {
        val unused = declared.toSet() - used
        assertTrue(unused.isEmpty(), "declared and never used: $unused")
    }

    @Test
    fun `every name carries the sheets prefix`() {
        assertTrue(declared.all { it.startsWith("reader_sheets_") })
    }

    @Test
    fun `the file has no dash used as punctuation`() {
        assertTrue(!xml.contains('\u2014'))
        assertTrue(!xml.contains('\u2013'))
        assertTrue(!xml.contains("-".repeat(2)))
    }
}
