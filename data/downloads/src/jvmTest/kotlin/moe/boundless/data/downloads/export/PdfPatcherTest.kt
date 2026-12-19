package moe.boundless.data.downloads.export

import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PdfPatcherTest {
    private fun resource(name: String): ByteArray =
        checkNotNull(PdfPatcherTest::class.java.getResourceAsStream("/$name")) { "missing $name" }.readBytes()

    // A PDF made by the comic PDF writer: five pages, one picture each.
    private fun ownPdf(pages: Int): ByteArray {
        val buffer = Buffer()
        val writer = PdfWriter(buffer)
        repeat(pages) { writer.addPage(PdfImage(4, 6, "/DeviceGray", 8, "/DCTDecode", null, ByteArray(12))) }
        writer.finish(PdfInfo("Own", null, null, 0L), emptyList(), rightToLeft = false)
        return buffer.readByteArray()
    }

    private fun patchFor(lastPage: Int) =
        PdfPatch(
            title = "Tést (one)",
            author = "Ann",
            subject = "About it",
            keywords = "Action, Drama",
            language = "ar",
            rightToLeft = true,
            outline = listOf(PdfOutlineEntry("Cover", 0), PdfOutlineEntry("Chapter 2", lastPage)),
            labels =
                listOf(
                    PageLabelRange(0, PageLabelStyle.None, "Cover"),
                    PageLabelRange(1, PageLabelStyle.RomanLower),
                    PageLabelRange(2, PageLabelStyle.Decimal),
                ),
            links = listOf(PdfLink(1, 10.0, 20.5, 100.0, 40.0, lastPage)),
            nowEpochMillis = 1_792_677_789_000L,
        )

    private fun check(
        original: ByteArray,
        pageCount: Int,
        annotations: Int = 1,
    ) {
        val update = assertNotNull(PdfPatcher.update(MemoryPdfSource(original), patchFor(pageCount - 1)), "the file could not be updated")
        val combined = original + update
        // What was there is untouched.
        assertContentEquals(original, combined.copyOf(original.size))

        val source = MemoryPdfSource(combined)
        val index = assertNotNull(PdfPatcher.readIndex(source))
        val root = assertNotNull(index.trailer.ref("Root"))
        val catalog = assertNotNull(PdfPatcher.readDict(source, index, root.number))
        val pages = ArrayList<Int>()
        assertTrue(PdfPatcher.collectPages(source, index, assertNotNull(catalog.ref("Pages")).number, pages, HashSet(), 0))
        assertEquals(pageCount, pages.size)

        // The bookmark panel names the cover and the last chapter and goes to the right page objects.
        assertEquals("UseOutlines", catalog.name("PageMode"))
        val outlines = assertNotNull(PdfPatcher.readDict(source, index, (catalog["Outlines"] as PdfRef).number))
        assertEquals("2", (outlines["Count"] as PdfNumber).raw)
        val first = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(outlines.ref("First")).number))
        assertEquals("(Cover)", (first["Title"] as PdfString).raw)
        assertEquals(pages[0], ((first["Dest"] as PdfArray).items[0] as PdfRef).number)
        val last = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(outlines.ref("Last")).number))
        assertEquals(pages.last(), ((last["Dest"] as PdfArray).items[0] as PdfRef).number)

        // Page numbers as a book has them, and the direction.
        val labels = ((catalog["PageLabels"] as PdfDict)["Nums"] as PdfArray).items
        assertEquals(6, labels.size)
        assertEquals("r", (labels[3] as PdfDict).name("S"))
        assertEquals("D", (labels[5] as PdfDict).name("S"))
        assertEquals("R2L", (catalog["ViewerPreferences"] as PdfDict).name("Direction"))
        assertEquals("(ar)", (catalog["Lang"] as PdfString).raw)

        // The contents link sits on page 1 and goes to the last page.
        val annots = ((PdfPatcher.readDict(source, index, pages[1]))!!["Annots"] as PdfArray).items
        assertEquals(annotations, annots.size)
        val link = assertNotNull(PdfPatcher.readDict(source, index, (annots.last() as PdfRef).number))
        assertEquals("Link", link.name("Subtype"))
        assertEquals(pages.last(), ((link["Dest"] as PdfArray).items[0] as PdfRef).number)
        assertTrue("20.5" in (link["Rect"] as PdfArray).text())

        // The details are the book's and the old ones that are not replaced stay.
        val info = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(index.trailer.ref("Info")).number))
        assertEquals("(Boundless)", (info["Producer"] as PdfString).raw)
        assertTrue((info["Title"] as PdfString).raw.startsWith("<FEFF"), "a title with an accent is written as UTF-16")
        assertEquals("(Ann)", (info["Author"] as PdfString).raw)

        // Every page is still reachable from the new file: the earlier objects were not lost.
        for (page in pages) assertNotNull(PdfPatcher.readDict(source, index, page))
    }

    @Test
    fun `a pdf from skia gets its bookmarks, page numbers, links and details`() = check(resource("skia-sample.pdf"), 3)

    @Test
    fun `a pdf from core graphics gets its bookmarks, page numbers, links and details`() = check(resource("coregraphics-sample.pdf"), 5)

    @Test
    fun `a pdf from the comic writer gets them too, and a second update stacks on the first`() {
        val original = ownPdf(5)
        check(original, 5)
        val once = original + PdfPatcher.update(MemoryPdfSource(original), patchFor(4))!!
        check(once, 5, annotations = 2)
    }

    @Test
    fun `a file it cannot read is left alone`() {
        assertNull(PdfPatcher.update(MemoryPdfSource("not a pdf".encodeToByteArray()), patchFor(1)))
        assertNull(PdfPatcher.update(MemoryPdfSource(ByteArray(0)), patchFor(1)))
        // A cross reference stream (PDF 1.5) is not a classic table: not touched.
        val stream = "%PDF-1.5\n7 0 obj\n<< /Type /XRef /Size 8 >>\nstream\n\nendstream\nendobj\nstartxref\n9\n%%EOF\n"
        assertNull(PdfPatcher.update(MemoryPdfSource(stream.encodeToByteArray()), patchFor(1)))
    }

    @Test
    fun `a bookmark to a page that is not there is dropped`() {
        val original = ownPdf(2)
        val patch =
            PdfPatch("T", null, null, null, null, false, listOf(PdfOutlineEntry("Gone", 9)), emptyList(), emptyList(), 0L)
        val update = assertNotNull(PdfPatcher.update(MemoryPdfSource(original), patch))
        val source = MemoryPdfSource(original + update)
        val index = assertNotNull(PdfPatcher.readIndex(source))
        val catalog = assertNotNull(PdfPatcher.readDict(source, index, assertNotNull(index.trailer.ref("Root")).number))
        assertNull(catalog["Outlines"])
        assertEquals("L2R", (catalog["ViewerPreferences"] as PdfDict).name("Direction"))
    }
}
