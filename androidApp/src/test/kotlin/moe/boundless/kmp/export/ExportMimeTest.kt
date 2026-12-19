package moe.boundless.kmp.export

import kotlin.test.Test
import kotlin.test.assertEquals

class ExportMimeTest {
    @Test
    fun `each kind of file shares under its own type`() {
        assertEquals(ExportMime.CBZ, ExportMime.of(listOf("A - 1.cbz", "A - 2.CBZ")))
        assertEquals(ExportMime.EPUB, ExportMime.of(listOf("A.epub")))
        assertEquals(ExportMime.PDF, ExportMime.of(listOf("A.pdf")))
        assertEquals(ExportMime.ZIP, ExportMime.of(listOf("A.zip")))
        assertEquals(ExportMime.HTML, ExportMime.of(listOf("A.html")))
        assertEquals(ExportMime.TEXT, ExportMime.of(listOf("A.txt")))
    }

    @Test
    fun `a mix of kinds is any file`() {
        assertEquals(ExportMime.ANY, ExportMime.of(listOf("A.cbz", "A.pdf")))
    }
}
