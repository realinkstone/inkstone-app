package moe.boundless.kmp.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.ResourceFont
import moe.boundless.core.model.design.UiFont
import moe.boundless.kmp.R
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bundled interface face: four static weights, a family file that names them and the Compose family built from them. */
class BricolageFontTest {
    private val fonts = File("src/main/res/font")
    private val weights = mapOf("regular" to 400, "medium" to 500, "semibold" to 600, "bold" to 700)

    @Test
    fun `four font files ship and each is a true type font`() {
        for (name in weights.keys) {
            val file = File(fonts, "bricolage_grotesque_$name.ttf")
            assertTrue(file.length() > 50_000, "${file.name} is missing or too small")
            val magic = file.inputStream().use { stream -> ByteArray(4).also { stream.read(it) } }
            assertEquals(listOf<Byte>(0, 1, 0, 0), magic.toList(), "${file.name} is not a true type font")
        }
    }

    @Test
    fun `the family file names each file at its weight`() {
        val text = File(fonts, "bricolage_grotesque.xml").readText()
        for ((name, weight) in weights) {
            val entry = "android:font=\"@font/bricolage_grotesque_$name\""
            val start = text.indexOf(entry)
            assertTrue(start >= 0, "the family does not name $name")
            val block = text.substring(start, text.indexOf("/>", start))
            assertTrue("android:fontWeight=\"$weight\"" in block, "$name is not at weight $weight")
            assertTrue("android:fontStyle=\"normal\"" in block, "$name is not normal")
        }
    }

    @Test
    fun `the compose family has the four weights in order`() {
        val family = PanelFonts.bricolage as FontListFontFamily
        val resources =
            listOf(
                R.font.bricolage_grotesque_regular,
                R.font.bricolage_grotesque_medium,
                R.font.bricolage_grotesque_semibold,
                R.font.bricolage_grotesque_bold,
            )
        assertEquals(resources, family.fonts.map { (it as ResourceFont).resId })
        assertEquals(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold), family.fonts.map { it.weight })
    }

    @Test
    fun `the device face is the default family`() {
        assertEquals(FontFamily.Default, PanelFonts.family(UiFont.System))
    }
}
