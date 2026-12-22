package moe.boundless.desktop.reader

import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageDecoderTest {
    @Test
    fun `the size comes from the header`() {
        val bytes = ReaderFixtures.page(640, 900, 0)
        assertEquals(PageDims(640, 900), PageDecoder.dims(bytes))
    }

    @Test
    fun `bytes no codec reads have no size and no picture`() {
        val junk = ByteArray(64) { it.toByte() }
        assertNull(PageDecoder.dims(junk))
        assertNull(PageDecoder.decode(junk, 800))
    }

    @Test
    fun `an ordinary page is one band at the width asked for`() {
        val page = assertNotNull(PageDecoder.decode(ReaderFixtures.page(800, 1200, 1), 400))
        assertEquals(800, page.sourceWidth)
        assertEquals(1200, page.sourceHeight)
        assertEquals(400, page.width)
        assertEquals(600, page.height)
        assertEquals(1, page.bands.size)
        assertEquals(400L * 600 * 4, page.bytes)
        page.close()
    }

    @Test
    fun `a page is never made bigger than it is`() {
        val page = assertNotNull(PageDecoder.decode(ReaderFixtures.page(300, 400, 2), 2000))
        assertEquals(300, page.width)
        assertEquals(400, page.height)
        page.close()
    }

    @Test
    fun `a very tall page is cut into bands that no texture limit can touch`() {
        val page = assertNotNull(PageDecoder.decode(ReaderFixtures.page(900, 16000, 3), 900))
        assertEquals(16000, page.height)
        assertTrue(page.bands.size >= 8, "${page.bands.size} bands")
        assertTrue(page.bands.all { it.height <= PageDecoder.BAND_HEIGHT && it.image.height == it.height })
        assertEquals(16000, page.bands.sumOf { it.height })
        // The bands follow one another with no gap and no overlap.
        var next = 0
        for (band in page.bands) {
            assertEquals(next, band.top)
            next += band.height
        }
        page.close()
    }

    @Test
    fun `a tall page decoded smaller keeps its shape`() {
        val page = assertNotNull(PageDecoder.decode(ReaderFixtures.page(900, 16000, 4), 450))
        assertEquals(450, page.width)
        assertEquals(8000, page.height)
        assertEquals(8000, page.bands.sumOf { it.height })
        page.close()
    }

    @Test
    fun `a JPEG decodes as well as a PNG`() {
        val page = assertNotNull(PageDecoder.decode(ReaderFixtures.page(500, 700, 5, EncodedImageFormat.JPEG), 500))
        assertEquals(500, page.width)
        assertEquals(700, page.height)
        page.close()
    }

    @Test
    fun `the corner of a decoded page keeps its colour`() {
        val page = assertNotNull(PageDecoder.decode(ReaderFixtures.page(200, 300, 0), 200))
        val grid = assertNotNull(PageDecoder.grid(page, 32))
        // Page 0 is the blue one; a band of shadow darkens only the first rows.
        val pixel = grid.rgb(grid.width - 1, grid.height / 2)
        assertTrue((pixel and 0xFF) > 0xA0, "blue channel of ${pixel.toString(16)}")
        page.close()
    }

    @Test
    fun `a page within the limit keeps the size asked for`() {
        assertEquals(900 to 16000, PageDecoder.sizeFor(900, 16000, 900))
        assertEquals(450 to 8000, PageDecoder.sizeFor(900, 16000, 450))
        assertEquals(300 to 400, PageDecoder.sizeFor(300, 400, 2000))
    }

    @Test
    fun `a page past the limit is held to it and keeps its shape`() {
        val (width, height) = PageDecoder.sizeFor(4000, 100000, 4000)
        assertTrue(width.toLong() * height * 4 <= PageDecoder.MAX_PAGE_BYTES, "$width by $height")
        assertTrue(width in 1600..1640, "width $width")
        assertEquals(25.0, height.toDouble() / width, 0.1)
    }
}
