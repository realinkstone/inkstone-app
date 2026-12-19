package moe.boundless.kmp.shortcuts

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The four vector drawables of the shortcuts, read as the files they are. */
class ShortcutResourcesTest {
    private val names = listOf("library", "browse", "search", "history")

    private fun drawable(name: String) = File("src/main/res/drawable/ic_shortcut_$name.xml")

    @Test
    fun `there is one drawable for each of the four shortcuts`() {
        for (name in names) {
            assertTrue(drawable(name).isFile, "ic_shortcut_$name.xml")
        }
    }

    @Test
    fun `each is a 24 dp vector with a path`() {
        for (name in names) {
            val text = drawable(name).readText()

            assertTrue(text.contains("<vector"), name)
            assertTrue(text.contains("android:width=\"24dp\""), name)
            assertTrue(text.contains("android:viewportWidth=\"24\""), name)
            assertEquals(1, Regex("<path").findAll(text).count(), name)
            assertTrue(Regex("android:pathData=\"M[^\"]+\"").containsMatchIn(text), name)
        }
    }

    @Test
    fun `no drawable uses a dash as punctuation`() {
        for (name in names) {
            val text = drawable(name).readText()

            assertFalse(text.contains(Char(0x2014)), "$name has an em dash")
            assertFalse(text.contains(Char(0x2013)), "$name has an en dash")
            assertFalse(text.contains("-" + "-"), "$name has two hyphens")
        }
    }

    @Test
    fun `the four glyphs are different`() {
        val paths = names.map { Regex("android:pathData=\"([^\"]+)\"").find(drawable(it).readText())!!.groupValues[1] }

        assertEquals(names.size, paths.toSet().size)
    }
}
