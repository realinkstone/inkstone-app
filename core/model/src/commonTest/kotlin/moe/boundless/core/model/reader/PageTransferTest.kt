package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PageTransferTest {
    @Test
    fun `a size is kilobytes under a megabyte and megabytes with a tenth above`() {
        assertEquals("0 KB", PageTransfer.size(0))
        assertEquals("1 KB", PageTransfer.size(1024))
        assertEquals("120 KB", PageTransfer.size(120 * 1024))
        assertEquals("1.0 MB", PageTransfer.size(1024 * 1024))
        assertEquals("1.4 MB", PageTransfer.size((1.4 * 1024 * 1024).toLong()))
        assertEquals("12.5 MB", PageTransfer.size((12.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `the readout shows loaded over total when the total is known`() {
        assertEquals("120 KB / 1.4 MB", PageTransfer.readout(120 * 1024, (1.4 * 1024 * 1024).toLong()))
        assertEquals("120 KB", PageTransfer.readout(120 * 1024, null))
        assertEquals("120 KB", PageTransfer.readout(120 * 1024, 0))
        assertEquals("0 KB", PageTransfer.readout(0, 1), "a total of one byte is no page size")
        assertEquals("120 KB", PageTransfer.readout(120 * 1024, 5 * 1024), "a total below what came is no page size")
    }

    @Test
    fun `the share needs a known total and stays inside zero to one`() {
        assertEquals(0.25f, PageTransfer.fraction(25, 100))
        assertEquals(1f, PageTransfer.fraction(300, 100))
        assertNull(PageTransfer.fraction(25, null))
        assertNull(PageTransfer.fraction(25, 0))
    }
}
