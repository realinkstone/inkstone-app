package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class EpubReaderTest {
    private fun file(text: String) = text.encodeToByteArray()

    private val container =
        """<container><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>""" +
            """</rootfiles></container>"""

    private fun opf(
        manifest: String,
        spine: String,
        extraMetadata: String = "",
        guide: String = "",
    ) = """
        <package xmlns="http://www.idpf.org/2007/opf">
          <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
            <dc:title>The Book</dc:title><dc:creator>An Author</dc:creator><dc:description>About it.</dc:description>
            $extraMetadata
          </metadata>
          <manifest>$manifest</manifest>
          <spine>$spine</spine>
          $guide
        </package>
        """.trimIndent()

    private fun page(
        heading: String?,
        body: String,
    ) = "<html><body>${heading?.let { "<h2>$it</h2>" }.orEmpty()}$body</body></html>"

    private fun book(
        extra: Map<String, ByteArray> = emptyMap(),
        manifest: String =
            """<item id="a" href="a.xhtml" media-type="application/xhtml+xml"/>""" +
                """<item id="b" href="b.xhtml" media-type="application/xhtml+xml"/>""",
        spine: String = """<itemref idref="a"/><itemref idref="b"/>""",
        extraMetadata: String = "",
        guide: String = "",
    ) = MapArchive(
        mapOf(
            "META-INF/container.xml" to file(container),
            "OEBPS/content.opf" to file(opf(manifest, spine, extraMetadata, guide)),
            "OEBPS/a.xhtml" to file(page("One", "<p>First chapter text.</p>")),
            "OEBPS/b.xhtml" to file(page(null, "<p>Second chapter text.</p>")),
        ) + extra,
    )

    @Test
    fun `chapters come in the spine order with their headings`() {
        val long = "word ".repeat(40).trim()
        val read =
            EpubReader.read(
                book(
                    spine = """<itemref idref="b"/><itemref idref="a"/>""",
                    extra =
                        mapOf(
                            "OEBPS/a.xhtml" to file(page("One", "<p>First chapter text. $long</p>")),
                            "OEBPS/b.xhtml" to file(page(null, "<p>Second chapter text. $long</p>")),
                        ),
                ),
            )
        // The first document has no heading and is short, so it is the front of the book.
        assertEquals(listOf("Front Matter", "One"), read.chapters.map { it.title })
        assertEquals(
            listOf("Second chapter text. $long", "One\n\nFirst chapter text. $long"),
            read.chapters.map { it.text },
        )
    }

    @Test
    fun `short documents with no contents fold into one chapter named by the first heading`() {
        val read = EpubReader.read(book())
        val chapter = read.chapters.single()
        assertEquals("One", chapter.title)
        assertEquals("One\n\nFirst chapter text.\n\nSecond chapter text.", chapter.text)
    }

    @Test
    fun `the details come from the dublin core metadata whatever the prefix`() {
        val read = EpubReader.read(book())
        assertEquals("The Book", read.title)
        assertEquals("An Author", read.author)
        assertEquals("About it.", read.summary)
    }

    @Test
    fun `a spine item that is missing or empty is skipped`() {
        val read =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="a.xhtml"/><item id="gone" href="gone.xhtml"/><item id="e" href="e.xhtml"/>""",
                    spine = """<itemref idref="gone"/><itemref idref="e"/><itemref idref="a"/><itemref idref="nobody"/>""",
                    extra = mapOf("OEBPS/e.xhtml" to file("<html><body></body></html>")),
                ),
            )
        assertEquals(listOf("One"), read.chapters.map { it.title })
    }

    @Test
    fun `a copy protected book is refused whole`() {
        val protectedBook =
            MapArchive(book().names().associateWith { book().read(it)!! } + ("META-INF/encryption.xml" to file("<encryption/>")))
        val failure = assertFailsWith<EpubException> { EpubReader.read(protectedBook) }
        assertEquals("This EPUB is copy-protected and can't be imported.", failure.message)
    }

    @Test
    fun `a book without a container or a package says so`() {
        assertFailsWith<EpubException> { EpubReader.read(MapArchive(emptyMap())) }
        val noPackage = MapArchive(mapOf("META-INF/container.xml" to file("<container/>")))
        assertEquals("This EPUB has no readable package document.", assertFailsWith<EpubException> { EpubReader.read(noPackage) }.message)
        val missing = MapArchive(mapOf("META-INF/container.xml" to file(container)))
        assertEquals("This EPUB has no readable package document.", assertFailsWith<EpubException> { EpubReader.read(missing) }.message)
    }

    @Test
    fun `an href that is url encoded finds the entry under its raw name`() {
        val read =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="Chapter%201.xhtml"/>""",
                    spine = """<itemref idref="a"/>""",
                    extra = mapOf("OEBPS/Chapter 1.xhtml" to file(page("Spaced", "<p>Found.</p>"))),
                ),
            )
        assertEquals(listOf("Spaced"), read.chapters.map { it.title })
    }

    @Test
    fun `an href with dot dot resolves against the package folder`() {
        val read =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="../text/x.xhtml"/>""",
                    spine = """<itemref idref="a"/>""",
                    extra = mapOf("text/x.xhtml" to file(page("Up", "<p>Above.</p>"))),
                ),
            )
        assertEquals(listOf("Up"), read.chapters.map { it.title })
    }

    @Test
    fun `the cover is the item flagged cover image`() {
        val read =
            EpubReader.read(
                book(
                    manifest =
                        """<item id="a" href="a.xhtml"/>""" +
                            """<item id="c" href="images/front.jpg" media-type="image/jpeg" properties="cover-image"/>""",
                    spine = """<itemref idref="a"/>""",
                    extra = mapOf("OEBPS/images/front.jpg" to file("jpeg")),
                ),
            )
        assertEquals("OEBPS/images/front.jpg", read.coverPath)
    }

    @Test
    fun `the cover can be named by a cover meta by id or by file name`() {
        val byId =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="a.xhtml"/><item id="img1" href="p.png" media-type="image/png"/>""",
                    spine = """<itemref idref="a"/>""",
                    extraMetadata = """<meta name="cover" content="img1"/>""",
                    extra = mapOf("OEBPS/p.png" to file("png")),
                ),
            )
        assertEquals("OEBPS/p.png", byId.coverPath)
        val byName =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="a.xhtml"/><item id="x" href="img/front.png" media-type="image/png"/>""",
                    spine = """<itemref idref="a"/>""",
                    extraMetadata = """<meta name="cover" content="img/front.png"/>""",
                    extra = mapOf("OEBPS/img/front.png" to file("png")),
                ),
            )
        assertEquals("OEBPS/img/front.png", byName.coverPath)
    }

    @Test
    fun `the cover can be the guide reference an item called cover or the first picture of the first page`() {
        val guide =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="a.xhtml"/>""",
                    spine = """<itemref idref="a"/>""",
                    guide = """<guide><reference type="cover" href="cover.jpg"/></guide>""",
                    extra = mapOf("OEBPS/cover.jpg" to file("jpeg")),
                ),
            )
        assertEquals("OEBPS/cover.jpg", guide.coverPath)
        val named =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="a.xhtml"/><item id="z" href="img/book-cover.png" media-type="image/png"/>""",
                    spine = """<itemref idref="a"/>""",
                    extra = mapOf("OEBPS/img/book-cover.png" to file("png")),
                ),
            )
        assertEquals("OEBPS/img/book-cover.png", named.coverPath)
        val firstPicture =
            EpubReader.read(
                book(
                    manifest = """<item id="a" href="a.xhtml"/><item id="p" href="pics/1.jpg" media-type="image/jpeg"/>""",
                    spine = """<itemref idref="a"/>""",
                    extra =
                        mapOf(
                            "OEBPS/a.xhtml" to file("""<html><body><img src="pics/1.jpg"/><p>text</p></body></html>"""),
                            "OEBPS/pics/1.jpg" to file("jpeg"),
                        ),
                ),
            )
        assertEquals("OEBPS/pics/1.jpg", firstPicture.coverPath)
    }

    @Test
    fun `a book with no picture has no cover`() {
        assertNull(EpubReader.read(book()).coverPath)
    }

    @Test
    fun `a cover that is not in the archive is not offered`() {
        val read =
            EpubReader.read(
                book(
                    manifest =
                        """<item id="a" href="a.xhtml"/>""" +
                            """<item id="c" href="gone.jpg" media-type="image/jpeg" properties="cover-image"/>""",
                    spine = """<itemref idref="a"/>""",
                ),
            )
        assertNull(read.coverPath)
    }
}
