package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Picture books whose pages are not plain one picture documents: strips, background pictures and mixed pictures. */
class EpubPictureScanTest {
    private val container =
        """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""

    private val image = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

    private fun html(
        body: String,
        head: String = "",
        bodyAttributes: String = "",
    ) = """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Page</title>$head</head><body $bodyAttributes>$body</body></html>"""

    private fun pictureNames(count: Int) = (1..count).map { "p$it.jpg" }

    /** [docs] are the spine documents by their name in `OEBPS/`, [extra] other text files by their path there. */
    private fun archive(
        docs: List<Pair<String, String>>,
        images: List<String> = pictureNames(6),
        extra: Map<String, String> = emptyMap(),
        nav: List<Pair<String, String>>? = null,
    ): MapArchive {
        val manifest = StringBuilder()
        val spine = StringBuilder()
        val entries = LinkedHashMap<String, ByteArray>()
        entries["META-INF/container.xml"] = container.encodeToByteArray()
        docs.forEachIndexed { index, (name, text) ->
            manifest.append("""<item id="d$index" href="$name" media-type="application/xhtml+xml"/>""")
            spine.append("""<itemref idref="d$index"/>""")
            entries["OEBPS/$name"] = text.encodeToByteArray()
        }
        for (name in images) entries["OEBPS/images/$name"] = image
        for ((path, text) in extra) entries["OEBPS/$path"] = text.encodeToByteArray()
        if (nav != null) {
            manifest.append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            entries["OEBPS/nav.xhtml"] =
                (
                    """<html xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol>""" +
                        nav.joinToString("") { (title, href) -> """<li><a href="$href">$title</a></li>""" } +
                        "</ol></nav></body></html>"
                ).encodeToByteArray()
        }
        entries["OEBPS/content.opf"] =
            (
                """<package xmlns="http://www.idpf.org/2007/opf" version="3.0"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:title>Strip Book</dc:title></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>"""
            ).encodeToByteArray()
        return MapArchive(entries)
    }

    private fun paths(vararg names: String) = names.map { "OEBPS/images/$it" }

    @Test
    fun `one document holding every picture is a strip of pages`() {
        val body = pictureNames(6).joinToString("") { """<img src="images/$it"/>""" }
        val read = assertNotNull(EpubReader.pictures(archive(listOf("strip.xhtml" to html(body)))))
        assertEquals(paths("p1.jpg", "p2.jpg", "p3.jpg", "p4.jpg", "p5.jpg", "p6.jpg"), read.pages)
    }

    @Test
    fun `contents entries that point into a document split a strip into chapters`() {
        val names = pictureNames(12)
        val body =
            names
                .mapIndexed { index, name ->
                    val id =
                        when (index) {
                            0 -> """ id="one""""
                            6 -> """ id="two""""
                            else -> ""
                        }
                    """<img$id src="images/$name"/>"""
                }.joinToString("")
        val read =
            assertNotNull(
                EpubReader.pictures(
                    archive(
                        listOf("strip.xhtml" to html(body)),
                        images = names,
                        nav = listOf("One" to "strip.xhtml#one", "Two" to "strip.xhtml#two"),
                    ),
                ),
            )
        assertEquals(listOf("One", "Two"), read.chapters.map { it.title })
        assertEquals(listOf(0, 6), read.chapters.map { it.firstPage })
    }

    @Test
    fun `a style attribute background is a page`() {
        val docs = (1..4).map { "d$it.xhtml" to html("""<div style="background-image: url(images/p$it.jpg); width: 100%"></div>""") }
        val read = assertNotNull(EpubReader.pictures(archive(docs)))
        assertEquals(paths("p1.jpg", "p2.jpg", "p3.jpg", "p4.jpg"), read.pages)
    }

    @Test
    fun `a background from a style block counts and so does one inside a media rule`() {
        val plain =
            (1..2).map {
                "d$it.xhtml" to
                    html("""<div class="page"></div>""", """<style>.page { background: url('images/p$it.jpg') no-repeat }</style>""")
            }
        val wrapped =
            (3..4).map {
                "d$it.xhtml" to
                    html(
                        """<div class="page"></div>""",
                        """<style>@media screen { div.page { background-image: url("images/p$it.jpg") } }</style>""",
                    )
            }
        val read = assertNotNull(EpubReader.pictures(archive(plain + wrapped)))
        assertEquals(paths("p1.jpg", "p2.jpg", "p3.jpg", "p4.jpg"), read.pages)
    }

    @Test
    fun `a linked style sheet paints pages by class by id and on the body`() {
        val sheet =
            """
            /* pages */
            .one { background-image: url(../images/p1.jpg) }
            #two { background: url("../images/p2.jpg") center / cover }
            body.three { background-image: url('../images/p3.jpg'); }
            """.trimIndent()
        val link = """<link rel="stylesheet" type="text/css" href="css/pages.css"/>"""
        val docs =
            listOf(
                "a.xhtml" to html("""<div class="one"></div>""", link),
                "b.xhtml" to html("""<div id="two"></div>""", link),
                "c.xhtml" to html("", link, """class="three""""),
            )
        val read = assertNotNull(EpubReader.pictures(archive(docs, extra = mapOf("css/pages.css" to sheet))))
        assertEquals(paths("p1.jpg", "p2.jpg", "p3.jpg"), read.pages)
    }

    @Test
    fun `pictures and svg images in one document keep their order`() {
        val svg = """<svg xmlns:xlink="http://www.w3.org/1999/xlink"><image xlink:href="images/p1.jpg"/></svg>"""
        val body = """<img src="images/p3.jpg"/>$svg<img src="images/p2.jpg"/>"""
        val read = assertNotNull(EpubReader.pictures(archive(listOf("a.xhtml" to html(body)))))
        assertEquals(paths("p3.jpg", "p1.jpg", "p2.jpg"), read.pages)
    }

    @Test
    fun `data pictures and pictures the book lacks are not pages`() {
        val docs =
            listOf(
                "a.xhtml" to html("""<img src="images/p1.jpg"/>"""),
                "b.xhtml" to html("""<div style="background-image: url(data:image/png;base64,AAAA)"></div><img src="images/p2.jpg"/>"""),
                "c.xhtml" to html("""<img src="images/missing.jpg"/>"""),
                "d.xhtml" to html("""<img src="https://example.com/p9.jpg"/>"""),
            )
        val read = assertNotNull(EpubReader.pictures(archive(docs)))
        assertEquals(paths("p1.jpg", "p2.jpg"), read.pages)
    }

    @Test
    fun `a novel whose pages carry a decorative background is still a novel`() {
        val long = "word ".repeat(80)
        val sheet = ".ornament { background-image: url(../images/p1.jpg) }"
        val link = """<link rel="stylesheet" href="css/book.css"/>"""
        val docs =
            (1..8).map { "c$it.xhtml" to html("""<div class="ornament"></div><p>$long</p>""", link) } +
                ("cover.xhtml" to html("""<img src="images/p2.jpg"/>"""))
        assertNull(EpubReader.pictures(archive(docs, extra = mapOf("css/book.css" to sheet))))
    }

    @Test
    fun `a rule with a pseudo element or an attribute test paints no page`() {
        val sheet =
            """
            .a::before { background-image: url(../images/p1.jpg) }
            div[data-x] { background-image: url(../images/p2.jpg) }
            * { background-image: url(../images/p3.jpg) }
            """.trimIndent()
        val link = """<link rel="stylesheet" href="css/x.css"/>"""
        val docs = (1..4).map { "d$it.xhtml" to html("""<div class="a" data-x="1"></div>""", link) }
        assertNull(EpubReader.pictures(archive(docs, extra = mapOf("css/x.css" to sheet))))
    }
}
