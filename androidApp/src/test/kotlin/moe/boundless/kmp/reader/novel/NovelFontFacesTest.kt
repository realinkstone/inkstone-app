package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.NovelFont
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fourteen faces, thirteen files and thirteen licences, and the two variable faces pinned to weight 400 (design 11.6). */
class NovelFontFacesTest {
    private val fonts = File("src/main/res/font")
    private val raw = File("src/main/res/raw")

    private fun files(
        dir: File,
        prefix: String,
        vararg extensions: String,
    ): List<File> = dir.listFiles().orEmpty().filter { f -> f.name.startsWith(prefix) && extensions.any { f.name.endsWith(it) } }

    @Test
    fun `fourteen faces map to the system face and thirteen bundled families`() {
        assertEquals(14, NovelFont.entries.size)
        assertNull(NovelFontFaces.resOf(NovelFont.System))
        val ids = NovelFont.entries.filter { it != NovelFont.System }.map { assertNotNull(NovelFontFaces.resOf(it), it.name) }
        assertEquals(13, ids.size)
        assertEquals(13, ids.toSet().size, "two faces share a family")
        assertEquals(NovelFont.entries.filter { it != NovelFont.System }, NovelFontFaces.bundled)
    }

    @Test
    fun `the count of font files is thirteen for the fourteen faces`() {
        val faces = files(fonts, "novel_", "_regular.ttf", "_regular.otf")
        assertEquals(13, faces.size, faces.joinToString { it.name })
        assertEquals(12, faces.count { it.name.endsWith(".ttf") })
        assertEquals(listOf("novel_opendyslexic_regular.otf"), faces.filter { it.name.endsWith(".otf") }.map { it.name })
    }

    @Test
    fun `every face has a family file that names its font file and no two share a name`() {
        val families = files(fonts, "novel_", ".xml")
        assertEquals(13, families.size)
        for (family in families) {
            val name = family.name.removeSuffix(".xml")
            val text = family.readText()
            assertTrue("android:font=\"@font/${name}_regular\"" in text, "${family.name} does not name its file")
            assertTrue("android:fontWeight=\"400\"" in text)
            val file = files(fonts, "${name}_regular", ".ttf", ".otf")
            assertEquals(1, file.size, "no font file for ${family.name}")
        }
    }

    @Test
    fun `lexend and libre baskerville pin the weight to 400 and no other face carries a variation`() {
        val pinned = setOf("novel_lexend.xml", "novel_libre_baskerville.xml")
        for (family in files(fonts, "novel_", ".xml")) {
            val text = family.readText()
            if (family.name in pinned) {
                assertTrue("android:fontVariationSettings=\"'wght' 400\"" in text, family.name)
            } else {
                assertFalse("fontVariationSettings" in text, family.name)
            }
        }
        assertEquals(2, pinned.count { File(fonts, it).exists() })
    }

    @Test
    fun `there are thirteen licence texts and each is a text of a family`() {
        val licences = files(raw, "novel_licence_", ".txt")
        assertEquals(13, licences.size)
        for (licence in licences) assertTrue(licence.length() > 1_000, "${licence.name} is too short to be a licence")
        val families = files(fonts, "novel_", ".xml").map { it.name.removePrefix("novel_").removeSuffix(".xml") }.toSet()
        assertEquals(families, licences.map { it.name.removePrefix("novel_licence_").removeSuffix(".txt") }.toSet())
    }
}
