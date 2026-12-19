package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a whole EPUB gives: its chapters from the contents, from its own structure, and what it refuses. */
class EpubBookChaptersTest {
    private fun words(
        word: String,
        count: Int = 150,
    ) = List(count) { word }.joinToString(" ")

    private fun page(body: String) = """<html xmlns="http://www.w3.org/1999/xhtml"><body>$body</body></html>"""

    private fun navDoc(links: List<Pair<String, String>>) =
        """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>""" +
            """<nav epub:type="toc"><h1>Table of Contents</h1><ol>""" +
            links.joinToString("\n") { (title, href) -> """<li><a href="$href">$title</a></li>""" } +
            "</ol></nav></body></html>"

    private fun ncx(points: List<Pair<String, String>>) =
        """<?xml version="1.0"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><navMap>""" +
            points
                .mapIndexed { i, (title, src) ->
                    """<navPoint id="n$i" playOrder="${i + 1}"><navLabel><text>$title</text></navLabel><content src="$src"/></navPoint>"""
                }.joinToString("\n") +
            "</navMap></ncx>"

    // A real EPUB package in memory. [docs] are the spine documents in order, under OEBPS/. [nav] is an EPUB 3 navigation document and
    // [ncx] an EPUB 2 one.
    private fun epub(
        docs: Map<String, String>,
        nav: String? = null,
        ncx: String? = null,
        title: String = "Sample Book",
        author: String = "An Author",
        encryption: String? = null,
    ): MapArchive {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        docs.keys.forEachIndexed { i, name ->
            manifest.append("""<item id="d$i" href="$name" media-type="application/xhtml+xml"/>""")
            spine.append("""<itemref idref="d$i"/>""")
        }
        if (nav != null) {
            manifest.append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            spine.append("""<itemref idref="nav" linear="no"/>""")
        }
        if (ncx != null) manifest.append("""<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""")
        val files = LinkedHashMap<String, ByteArray>()
        files["META-INF/container.xml"] =
            """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""".encodeToByteArray()
        if (encryption != null) files["META-INF/encryption.xml"] = encryption.encodeToByteArray()
        files["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>$title</dc:title><dc:creator>$author</dc:creator></metadata><manifest>$manifest</manifest>""" +
                    """<spine${if (ncx != null) """ toc="ncx"""" else ""}>$spine</spine></package>"""
            ).encodeToByteArray()
        for ((name, text) in docs) files["OEBPS/$name"] = text.encodeToByteArray()
        if (nav != null) files["OEBPS/nav.xhtml"] = nav.encodeToByteArray()
        if (ncx != null) files["OEBPS/toc.ncx"] = ncx.encodeToByteArray()
        return MapArchive(files)
    }

    private fun titles(archive: MapArchive) = EpubReader.read(archive).chapters.map { it.title }

    @Test
    fun `chapters come from an EPUB 3 navigation document that is left out of the text`() {
        val read =
            EpubReader.read(
                epub(
                    docs =
                        mapOf(
                            "a.xhtml" to page("<h1>Wrong Heading</h1><p>${words("alpha")}</p>"),
                            "b.xhtml" to page("<p>${words("beta")}</p>"),
                            "c.xhtml" to page("<p>${words("gamma")}</p>"),
                        ),
                    nav = navDoc(listOf("The Gate" to "a.xhtml", "The Road" to "b.xhtml", "The Home" to "c.xhtml")),
                ),
            )
        assertEquals(listOf("The Gate", "The Road", "The Home"), read.chapters.map { it.title })
        assertTrue(read.chapters[1].text.startsWith("beta"))
        for (chapter in read.chapters) assertFalse("Table of Contents" in chapter.text)
    }

    @Test
    fun `chapters come from an EPUB 2 NCX`() {
        val read =
            epub(
                docs = mapOf("one.xhtml" to page("<p>${words("alpha")}</p>"), "two.xhtml" to page("<p>${words("beta")}</p>")),
                ncx = ncx(listOf("First" to "one.xhtml", "Second" to "two.xhtml")),
            )
        assertEquals(listOf("First", "Second"), titles(read))
    }

    @Test
    fun `chapters come from links into one big document`() {
        val read =
            EpubReader.read(
                epub(
                    docs =
                        mapOf(
                            "book.xhtml" to
                                page(
                                    """<h2 id="c1">Dawn</h2><p>${words("alpha")}</p>""" +
                                        """<h2 id="c2">Noon</h2><p>${words("beta")}</p>""" +
                                        """<h2 id="c3">Dusk</h2><p>${words("gamma")}</p>""",
                                ),
                        ),
                    nav = navDoc(listOf("Dawn" to "book.xhtml#c1", "Noon" to "book.xhtml#c2", "Dusk" to "book.xhtml#c3")),
                ),
            )
        assertEquals(listOf("Dawn", "Noon", "Dusk"), read.chapters.map { it.title })
        assertTrue(read.chapters[0].text.startsWith("Dawn"))
        assertFalse("beta" in read.chapters[0].text)
        assertTrue("gamma" in read.chapters[2].text)
    }

    @Test
    fun `chapters come from percent encoded links`() {
        val read =
            epub(
                docs = mapOf("Chapter 1.xhtml" to page("<p>${words("alpha")}</p>"), "Chapter 2.xhtml" to page("<p>${words("beta")}</p>")),
                nav = navDoc(listOf("One" to "Chapter%201.xhtml", "Two" to "Chapter%202.xhtml")),
            )
        assertEquals(listOf("One", "Two"), titles(read))
    }

    @Test
    fun `chapters come from the spine when there is no contents at all`() {
        val read =
            epub(docs = mapOf("a.xhtml" to page("<h1>Opening</h1><p>${words("alpha")}</p>"), "b.xhtml" to page("<p>${words("beta")}</p>")))
        assertEquals(listOf("Opening", "Chapter 2"), titles(read))
    }

    @Test
    fun `chapters come from the headings of a book that is one document`() {
        val read =
            epub(docs = mapOf("all.xhtml" to page("<h2>Alpha</h2><p>${words("a")}</p><h2>Beta</h2><p>${words("b")}</p>")))
        assertEquals(listOf("Alpha", "Beta"), titles(read))
    }

    @Test
    fun `a broken contents page only costs the contents`() {
        val read =
            epub(
                docs =
                    mapOf(
                        "a.xhtml" to page("<h1>One</h1><p>${words("alpha")}</p>"),
                        "b.xhtml" to page("<h1>Two</h1><p>${words("beta")}</p>"),
                    ),
                ncx = "not xml <<<",
            )
        assertEquals(listOf("One", "Two"), titles(read))
    }

    @Test
    fun `a contents entry that links outside the book is ignored`() {
        val read =
            epub(
                docs = mapOf("a.xhtml" to page("<p>${words("alpha")}</p>"), "b.xhtml" to page("<p>${words("beta")}</p>")),
                nav = navDoc(listOf("One" to "a.xhtml", "Web" to "https://example.com/x", "Two" to "b.xhtml")),
            )
        assertEquals(listOf("One", "Two"), titles(read))
    }

    @Test
    fun `the details still come through`() {
        val read =
            EpubReader.read(
                epub(docs = mapOf("a.xhtml" to page("<p>${words("alpha")}</p>")), title = "My Novel", author = "Some One"),
            )
        assertEquals("My Novel", read.title)
        assertEquals("Some One", read.author)
    }

    @Test
    fun `a book with one chapter has one chapter`() {
        val read = EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>${words("alpha", 40)}</p>"))))
        assertEquals(1, read.chapters.size)
    }

    // ---- copy protection

    @Test
    fun `a book that only scrambles its fonts is not copy protected`() {
        val fonts =
            """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container">""" +
                """<EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#">""" +
                """<EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/>""" +
                """<CipherData><CipherReference URI="OEBPS/f.otf"/></CipherData></EncryptedData></encryption>"""
        val read = EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>${words("alpha")}</p>")), encryption = fonts))
        assertEquals(1, read.chapters.size)
    }

    @Test
    fun `a book with Adobe font scrambling is not copy protected either`() {
        val fonts =
            """<encryption><EncryptedData><EncryptionMethod Algorithm="http://ns.adobe.com/pdf/enc#RC"/>""" +
                """<CipherData><CipherReference URI="OEBPS/f.otf"/></CipherData></EncryptedData></encryption>"""
        EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>${words("alpha")}</p>")), encryption = fonts))
    }

    @Test
    fun `a book whose text is encrypted is refused whole`() {
        val drm =
            """<encryption><EncryptedData><EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/>""" +
                """<CipherData><CipherReference URI="OEBPS/a.xhtml"/></CipherData></EncryptedData></encryption>"""
        val failure =
            assertFailsWith<EpubException> { EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>x</p>")), encryption = drm)) }
        assertEquals("This EPUB is copy-protected and can't be imported.", failure.message)
    }

    @Test
    fun `one protected resource among scrambled fonts still refuses the book`() {
        val mixed =
            """<encryption><EncryptedData><EncryptionMethod Algorithm="http://www.idpf.org/2008/embedding"/></EncryptedData>""" +
                """<EncryptedData><EncryptionMethod Algorithm="urn:vendor:drm"/></EncryptedData></encryption>"""
        assertFailsWith<EpubException> { EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>x</p>")), encryption = mixed)) }
    }

    @Test
    fun `an encryption file that declares nothing it can be read by is copy protection`() {
        assertFailsWith<EpubException> { EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>x</p>")), encryption = "<encryption/>")) }
        assertFailsWith<EpubException> { EpubReader.read(epub(docs = mapOf("a.xhtml" to page("<p>x</p>")), encryption = "garbage <<<")) }
    }
}
