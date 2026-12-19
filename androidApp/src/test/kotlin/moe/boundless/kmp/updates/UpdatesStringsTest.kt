package moe.boundless.kmp.updates

import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reads `strings_updates.xml` and the notification icon as the files they are, because the plain JVM tests have no resources. */
class UpdatesStringsTest {
    private val file = File("src/main/res/values/strings_updates.xml")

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
    fun `every resource name carries the updates prefix`() {
        assertTrue(strings.isNotEmpty())
        assertTrue(
            strings.keys.all {
                it.startsWith("updates_")
            },
            "names without the prefix: ${strings.keys.filterNot { it.startsWith("updates_") }}",
        )
    }

    @Test
    fun `the channel is named and described as in the Flutter app`() {
        assertEquals("Library Updates", strings["updates_channel_name"])
        assertEquals("New chapters found for a title in your library.", strings["updates_channel_description"])
    }

    @Test
    fun `no text uses a dash as punctuation`() {
        val text = file.readText()
        assertFalse(text.contains(Char(0x2014)), "an em dash")
        assertFalse(text.contains(Char(0x2013)), "an en dash")
        assertFalse(text.contains("-" + "-"), "two hyphens")
    }

    @Test
    fun `the notification icon is a white vector`() {
        val icon = File("src/main/res/drawable/ic_notification_chapters.xml").readText()

        assertTrue("<vector" in icon)
        assertTrue("#FFFFFF" in icon, "a status bar icon is drawn in white")
    }
}
