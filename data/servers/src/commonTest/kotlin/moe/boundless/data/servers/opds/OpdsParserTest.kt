package moe.boundless.data.servers.opds

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OpdsParserTest {
    @Test
    fun `a navigation feed has its sections and the search link`() {
        val feed = assertNotNull(OpdsParser.parse(atomRoot, OPDS_BASE))
        assertEquals("Calibre Library", feed.title)
        assertEquals(listOf("Recently added", "Authors"), feed.entries.map { it.title })
        assertTrue(feed.entries.none { it.isBook })
        assertEquals("$OPDS_ORIGIN/opds/new", feed.entries[0].navigation?.href)
        assertEquals("$OPDS_ORIGIN/opds/authors", feed.entries[1].navigation?.href)
        assertEquals("$OPDS_ORIGIN/opds/osd", feed.search?.href)
        assertNull(feed.next)
    }

    @Test
    fun `an acquisition feed has books a page stream a section and the next link`() {
        val feed = assertNotNull(OpdsParser.parse(atomBooks, "$OPDS_BASE/new"))
        assertEquals("$OPDS_ORIGIN/opds/new?offset=60", feed.next)
        val dune = feed.entries[0]
        assertEquals("Frank Herbert", dune.author)
        assertEquals("Spice & sand.", dune.summary)
        assertTrue(dune.isBook)
        assertEquals(listOf("/get/1.pdf", "/get/1.epub").map { OPDS_ORIGIN + it }, dune.acquisitions.map { it.href })
        assertEquals("$OPDS_ORIGIN/thumb/1.jpg", dune.thumbnail)
        assertEquals("$OPDS_ORIGIN/cover/1.jpg", dune.image)
        assertNull(dune.navigation)

        val pages = feed.entries[1]
        assertEquals(3, pages.stream?.count)
        assertEquals("$OPDS_ORIGIN/pse/2/{pageNumber}?w={maxWidth}", pages.stream?.href)
        assertEquals("$OPDS_ORIGIN/thumb/2.jpg", pages.thumbnail)

        val series = feed.entries[2]
        assertFalse(series.isBook)
        assertEquals("$OPDS_ORIGIN/opds/series/9", series.navigation?.href)
        assertEquals("$OPDS_ORIGIN/thumb/s9.jpg", series.thumbnail)
    }

    @Test
    fun `a sample is not something to read`() {
        val feed = assertNotNull(OpdsParser.parse(atomBooks, "$OPDS_BASE/new"))
        assertFalse(feed.entries[4].isBook)
    }

    @Test
    fun `a 2 0 json catalog has navigation publications links and a search template`() {
        val feed = assertNotNull(OpdsParser.parse(opdsTwo, "$OPDS_BASE/v2"))
        assertEquals("Stump", feed.title)
        assertEquals("$OPDS_ORIGIN/opds/v2.0/new?page=2", feed.next)
        assertEquals("$OPDS_ORIGIN/opds/v2.0/search{?query}", feed.search?.href)
        assertEquals(listOf("Latest", "Libraries", "Vol 1"), feed.entries.map { it.title })
        assertEquals("$OPDS_ORIGIN/opds/v2.0/latest", feed.entries[0].navigation?.href)
        assertEquals("$OPDS_ORIGIN/opds/v2.0/libraries", feed.entries[1].navigation?.href)
        val book = feed.entries[2]
        assertEquals("A, B", book.author)
        assertEquals(12, book.stream?.count)
        assertEquals("$OPDS_ORIGIN/f/1.epub", book.acquisitions.single().href)
        assertEquals("$OPDS_ORIGIN/img/1-small.jpg", book.thumbnail)
        assertEquals("$OPDS_ORIGIN/img/1.jpg", book.image)
    }

    @Test
    fun `search templates expand for both styles and an open search description gives its template`() {
        assertEquals("/opds/search/one%20piece", OpdsParser.expand("/opds/search/{searchTerms}", "one piece"))
        assertEquals("/s?q=a%26b&n=", OpdsParser.expand("/s?q={searchTerms}&n={count?}", "a&b"))
        assertEquals("/search?query=x", OpdsParser.expand("/search{?query}", "x"))
        assertEquals("/search?a=1&query=x", OpdsParser.expand("/search?a=1{&query}", "x"))
        assertEquals("$OPDS_ORIGIN/opds/search/{searchTerms}", OpdsParser.searchTemplate(openSearch, "$OPDS_ORIGIN/opds/osd"))
    }

    @Test
    fun `things that are not catalogs are not read`() {
        assertNull(OpdsParser.parse("<html><body>nginx</body></html>", OPDS_BASE))
        assertNull(OpdsParser.parse("plain text", OPDS_BASE))
        assertNull(OpdsParser.parse("""{"hello":1}""", OPDS_BASE))
        assertNull(OpdsParser.parse("{broken", OPDS_BASE))
    }

    @Test
    fun `formats are told by type then by extension`() {
        fun format(
            type: String,
            href: String,
        ) = OpdsFormat.of(OpdsLink(REL_ACQUISITION, type, href))
        assertEquals(OpdsFormat.Epub, format("application/epub+zip", "/x"))
        assertEquals(OpdsFormat.Pdf, format("", "/x/book.PDF"))
        assertEquals(OpdsFormat.Mobi, format("application/x-mobipocket-ebook", "/x"))
        assertEquals(OpdsFormat.Cbz, format("application/zip", "/x/a.cbz"))
        assertEquals(OpdsFormat.Cbr, format("application/x-cbr", "/x"))
        assertEquals(OpdsFormat.Other, format("application/octet-stream", "/x/a.djvu"))
    }
}
