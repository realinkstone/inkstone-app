package moe.boundless.kmp.reader.wiring

import moe.boundless.kmp.reader.common.ReaderShare
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Reads the manifest and the provider's path file as the files they are: a plain JVM test has no merged manifest, and a wrong
 * word here fails only on a device (a recreated activity, or a share card that cannot be handed out).
 */
class ReaderManifestTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private fun parse(path: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(File(path))
            .documentElement

    private val manifest by lazy { parse("src/main/AndroidManifest.xml") }

    private fun elements(
        root: Element,
        tag: String,
    ): List<Element> = root.getElementsByTagName(tag).let { nodes -> List(nodes.length) { nodes.item(it) as Element } }

    private fun Element.attr(name: String): String = getAttributeNS(android, name)

    private fun provider(): Element = elements(manifest, "provider").single { it.attr("name") == "androidx.core.content.FileProvider" }

    @Test
    fun `the activity handles a keyboard or a D-pad being attached`() {
        val activity = elements(manifest, "activity").single { it.attr("name") == ".MainActivity" }

        val changes = activity.attr("configChanges").split("|")

        assertTrue("keyboard" in changes, "configChanges: $changes")
        assertTrue("navigation" in changes, "configChanges: $changes")
    }

    @Test
    fun `the activity still handles what it handled before`() {
        val activity = elements(manifest, "activity").single { it.attr("name") == ".MainActivity" }

        val changes = activity.attr("configChanges").split("|")

        for (change in listOf("orientation", "screenSize", "smallestScreenSize", "screenLayout", "keyboardHidden")) {
            assertTrue(change in changes, "missing $change in $changes")
        }
    }

    @Test
    fun `the share provider has the authority of the share card`() {
        assertEquals(ReaderShare.authority("\${applicationId}"), provider().attr("authorities"))
        assertEquals("\${applicationId}.reader.share", provider().attr("authorities"))
    }

    @Test
    fun `the share provider is private and grants read access`() {
        assertEquals("false", provider().attr("exported"))
        assertEquals("true", provider().attr("grantUriPermissions"))
    }

    @Test
    fun `the share provider reads the path file`() {
        val meta = elements(provider(), "meta-data").single()

        assertEquals("android.support.FILE_PROVIDER_PATHS", meta.attr("name"))
        assertEquals("@xml/${ReaderShare.PATHS_RESOURCE}", meta.attr("resource"))
    }

    @Test
    fun `the path file shares the cache directories of the cards, the exports, the error log, the rules and the camera and nothing else`() {
        val paths = parse("src/main/res/xml/${ReaderShare.PATHS_RESOURCE}.xml")

        val entries = (0 until paths.childNodes.length).mapNotNull { paths.childNodes.item(it) as? Element }

        assertEquals(6, entries.size)
        assertEquals(List(6) { "cache-path" }, entries.map { it.tagName })
        assertEquals(
            listOf("reader_share", "backup_share", "error_log_share", "export_share", "text_replace_share", "cover_capture"),
            entries.map {
                it.getAttribute("name")
            },
        )
        assertEquals(
            listOf(
                "${ReaderShare.DIRECTORY}/",
                "backup-share/",
                "error-log-share/",
                "boundless_export/",
                "text-replace-share/",
                "cover-capture/",
            ),
            entries.map { it.getAttribute("path") },
        )
    }

    @Test
    fun `there is one provider`() {
        assertNotNull(provider())
        assertEquals(1, elements(manifest, "provider").size)
    }
}
