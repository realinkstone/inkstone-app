package moe.boundless.core.model.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExportMarkupTest {
    @Test
    fun `escaping covers the five characters and drops what XML forbids`() {
        assertEquals("a &amp; b &lt;c&gt; &quot;d&quot; &apos;e&apos;", ExportMarkup.xmlEscape("a & b <c> \"d\" 'e'"))
        assertEquals("ab", ExportMarkup.xmlEscape("a\u0000\u0008b"))
        assertEquals("a\tb\nc", ExportMarkup.xmlEscape("a\tb\nc"))
        assertEquals("😀", ExportMarkup.xmlEscape("😀"))
    }

    @Test
    fun `paragraphs split on blank lines and join soft breaks`() {
        assertEquals(listOf("one two", "three"), ExportMarkup.splitParagraphs("one\ntwo\n\n\nthree\r\n"))
    }

    @Test
    fun `the timestamp is UTC`() {
        assertEquals("1970-01-01T00:00:00Z", ExportMarkup.epubTimestamp(0))
        assertEquals("2000-02-29T12:34:56Z", ExportMarkup.epubTimestamp(951_827_696_000L))
        assertEquals("2026-10-22T14:03:09Z", ExportMarkup.epubTimestamp(1_792_677_789_000L))
    }

    @Test
    fun `comic info lists the known fields in schema order`() {
        val xml =
            ExportMarkup.comicInfoXml(
                series = "S & Co",
                pageCount = 12,
                title = "Ch 3",
                number = 3.0,
                summary = "  ",
                writer = "W",
                genres = listOf("a", " ", "b"),
                rightToLeft = true,
            )
        val order =
            listOf(
                "<Title>",
                "<Series>",
                "<Number>3</Number>",
                "<Writer>",
                "<Genre>a, b</Genre>",
                "<PageCount>12",
                "<Manga>YesAndRightToLeft",
            )
        var from = 0
        for (tag in order) {
            val at = xml.indexOf(tag, from)
            assertTrue(at >= from, "$tag in order")
            from = at
        }
        assertTrue("<Series>S &amp; Co</Series>" in xml)
        assertFalse("<Summary>" in xml)
    }

    @Test
    fun `a fixed layout package says pre-paginated and a right to left spine`() {
        val meta = ExportMetadata("T", "urn:x", "en", rightToLeft = true)
        val opf =
            ExportMarkup.epubOpf(
                meta,
                listOf(EpubItem("nav", "nav.xhtml", "application/xhtml+xml", "nav")),
                listOf("nav"),
                fixedLayout = true,
                modifiedEpochMillis = 0,
                coverImageId = "c",
            )
        assertTrue("pre-paginated" in opf)
        assertTrue("page-progression-direction=\"rtl\"" in opf)
        assertTrue("<meta name=\"cover\" content=\"c\"/>" in opf)
        assertTrue("properties=\"nav\"" in opf)
    }

    @Test
    fun `comic info carries the language and the year plus the pages with the cover and the chapter bookmarks`() {
        val xml =
            ExportMarkup.comicInfoXml(
                series = "S",
                pageCount = 4,
                languageIso = "en",
                year = 2026,
                pages = listOf(ComicInfoPage(0, frontCover = true), ComicInfoPage(1, bookmark = "Ch <2>")),
            )
        assertTrue("<Year>2026</Year>" in xml && "<LanguageISO>en</LanguageISO>" in xml)
        assertTrue("<Page Image=\"0\" Type=\"FrontCover\" />" in xml)
        assertTrue("<Page Image=\"1\" Bookmark=\"Ch &lt;2&gt;\" />" in xml)
        assertFalse("<LanguageISO>" in ExportMarkup.comicInfoXml(series = "S", pageCount = 1, languageIso = "und"))
    }

    @Test
    fun `the direction is written either way in comic info and in the package`() {
        assertTrue("<Manga>No</Manga>" in ExportMarkup.comicInfoXml(series = "S", pageCount = 1, rightToLeft = false))
        assertTrue("<Manga>YesAndRightToLeft</Manga>" in ExportMarkup.comicInfoXml(series = "S", pageCount = 1, rightToLeft = true))
        val ltr =
            ExportMarkup.epubOpf(
                ExportMetadata("T", "urn:x", "en"),
                emptyList(),
                listOf("a"),
                fixedLayout = true,
                modifiedEpochMillis = 0,
            )
        assertTrue("page-progression-direction=\"ltr\"" in ltr && "horizontal-lr" in ltr)
        val rtl =
            ExportMarkup.epubOpf(
                ExportMetadata("T", "urn:x", "ar", rightToLeft = true),
                emptyList(),
                listOf("a"),
                fixedLayout = false,
                modifiedEpochMillis = 0,
            )
        assertTrue("page-progression-direction=\"rtl\"" in rtl)
    }

    @Test
    fun `pages made for a right to left book carry dir rtl and a left to right one does not`() {
        val rtlChapter = ExportMarkup.novelChapterXhtml("Chapter 1: A", "ar", listOf("text"), rightToLeft = true)
        assertTrue(" dir=\"rtl\"" in rtlChapter)
        assertFalse(" dir=" in ExportMarkup.novelChapterXhtml("Chapter 1: A", "en", listOf("text")))
        val meta = ExportMetadata("T", "urn:x", "ar", rightToLeft = true)
        assertTrue(" dir=\"rtl\"" in ExportMarkup.titlePageXhtml(meta))
        assertTrue(" dir=\"rtl\"" in ExportMarkup.fixedTitlePageXhtml(meta, 800, 1200))
        assertTrue(" dir=\"rtl\"" in ExportMarkup.epubNav("T", "ar", emptyList(), rightToLeft = true))
    }
}
