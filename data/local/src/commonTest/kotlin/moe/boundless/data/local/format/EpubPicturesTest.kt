package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpubPicturesTest {
    private val container =
        """<container><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>"""

    private val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

    private fun doc(body: String) =
        """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Page</title></head><body>$body</body></html>"""

    private fun imagePage(n: Int) = doc("""<div><img src="images/p$n.jpg" alt=""/></div>""")

    private fun svgPage(n: Int) =
        doc("""<svg xmlns:xlink="http://www.w3.org/1999/xlink"><image width="800" height="1200" xlink:href="images/p$n.jpg"/></svg>""")

    /** A book whose spine is [pages] documents, `pageOf` making each one, in a package with [extraMetadata] and [extraManifest]. */
    private fun book(
        pages: Int,
        pageOf: (Int) -> String = ::imagePage,
        extraMetadata: String = "",
        nav: List<Pair<String, Int>>? = null,
        extra: Map<String, ByteArray> = emptyMap(),
        encrypted: Boolean = false,
    ): MapArchive {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val entries = LinkedHashMap<String, ByteArray>()
        entries["META-INF/container.xml"] = container.encodeToByteArray()
        if (encrypted) entries["META-INF/encryption.xml"] = "<encryption/>".encodeToByteArray()
        for (n in 1..pages) {
            manifest.append("""<item id="p$n" href="p$n.xhtml" media-type="application/xhtml+xml"/>""")
            manifest.append("""<item id="i$n" href="images/p$n.jpg" media-type="image/jpeg"/>""")
            spine.append("""<itemref idref="p$n"/>""")
            entries["OEBPS/p$n.xhtml"] = pageOf(n).encodeToByteArray()
            entries["OEBPS/images/p$n.jpg"] = image
        }
        if (nav != null) {
            manifest.append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            entries["OEBPS/nav.xhtml"] =
                (
                    """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>""" +
                        nav.joinToString("") { (title, page) -> """<li><a href="p$page.xhtml">$title</a></li>""" } +
                        "</ol></nav></body></html>"
                ).encodeToByteArray()
        }
        entries["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>Volume One</dc:title><dc:creator>A Mangaka</dc:creator>$extraMetadata</metadata>""" +
                    """<manifest>$manifest</manifest><spine>$spine</spine></package>"""
            ).encodeToByteArray()
        entries.putAll(extra)
        return MapArchive(entries)
    }

    @Test
    fun `a book of picture pages lists them in spine order with its details`() {
        val read = assertNotNull(EpubReader.pictures(book(6)))
        assertEquals((1..6).map { "OEBPS/images/p$it.jpg" }, read.pages)
        assertEquals("Volume One", read.title)
        assertEquals("A Mangaka", read.author)
        assertTrue(read.chapters.isEmpty())
    }

    @Test
    fun `svg wrapped pictures count as pages`() {
        val read = assertNotNull(EpubReader.pictures(book(4, ::svgPage)))
        assertEquals(4, read.pages.size)
    }

    @Test
    fun `the contents split the pages into chapters and a short cover entry joins the first chapter`() {
        val read =
            assertNotNull(
                EpubReader.pictures(book(20, nav = listOf("Cover" to 1, "Chapter 1" to 2, "Chapter 2" to 11, "Credits" to 20))),
            )
        assertEquals(listOf("Chapter 1", "Chapter 2"), read.chapters.map { it.title })
        assertEquals(listOf(0, 10), read.chapters.map { it.firstPage })
        assertEquals(20, read.pages.size)
    }

    @Test
    fun `a contents that lists every page is not chapters`() {
        val read = assertNotNull(EpubReader.pictures(book(12, nav = (1..12).map { "Page $it" to it })))
        assertTrue(read.chapters.isEmpty())
    }

    @Test
    fun `a fixed layout book is pictures even when its pages carry text`() {
        val withText = { n: Int -> doc("""<p>${"speech bubble text ".repeat(20)}</p><img src="images/p$n.jpg"/>""") }
        val plain = EpubReader.pictures(book(5, withText))
        assertNull(plain)
        val fixed =
            EpubReader.pictures(book(5, withText, extraMetadata = """<meta property="rendition:layout">pre-paginated</meta>"""))
        assertEquals(5, assertNotNull(fixed).pages.size)
    }

    @Test
    fun `a novel with illustrations is not a picture book`() {
        val chapter = { n: Int -> doc("""<h1>Chapter $n</h1><p>${"words ".repeat(80)}</p><img src="images/p$n.jpg"/>""") }
        assertNull(EpubReader.pictures(book(8, chapter)))
    }

    @Test
    fun `a book with one picture is not a picture book`() {
        assertNull(EpubReader.pictures(book(1)))
    }

    @Test
    fun `an epub with no pictures at all is not one`() {
        assertNull(EpubReader.pictures(book(4, { n -> doc("<p>${"words ".repeat(60)} $n</p>") })))
    }

    @Test
    fun `a copy protected picture book is refused like any other`() {
        assertFailsWith<EpubException> { EpubReader.pictures(book(4, encrypted = true)) }
    }

    @Test
    fun `short chapters join the next and a short last one joins the one before`() {
        fun chapters(vararg starts: Pair<String, Int>) =
            EpubPictureChapters.split(starts.map { EpubPictureChapter(it.first, it.second) }, 30)
        assertEquals(
            listOf("A" to 0, "B" to 10),
            chapters("Front" to 0, "A" to 2, "B" to 10, "Back" to 29).map { it.title to it.firstPage },
        )
        // One chapter left over is no split.
        assertTrue(chapters("Cover" to 0, "Only" to 1).isEmpty())
        assertTrue(EpubPictureChapters.split(emptyList(), 30).isEmpty())
        // Entries past the last page are dropped, and entries at one page keep the later name.
        assertEquals(
            listOf("Two" to 0, "Three" to 15),
            chapters("One" to 0, "Two" to 0, "Three" to 15, "Gone" to 40).map { it.title to it.firstPage },
        )
    }
}
