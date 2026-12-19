package moe.boundless.kmp.reader.comic

import moe.boundless.kmp.reader.common.ReaderTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The benchmark module finds nodes by these exact strings, so a rename must fail here first. */
class ComicTagsTest {
    @Test
    fun `the comic tags are the names the benchmarks use`() {
        assertEquals("reader_paged", ComicTags.PAGED)
        assertEquals("reader_zoom_in", ComicTags.ZOOM_IN)
        assertEquals("reader_zoom_out", ComicTags.ZOOM_OUT)
        assertEquals("reader_end_block", ComicTags.END_BLOCK)
        assertEquals("reader_next_card", ComicTags.NEXT_CARD)
        assertEquals("reader_strip_divider", ComicTags.DIVIDER)
        assertEquals("reader_page_retry", ComicTags.PAGE_RETRY)
        assertEquals("reader_flash", ComicTags.FLASH)
        assertEquals("reader_dimmer", ComicTags.DIMMER)
    }

    @Test
    fun `no comic tag repeats and every one is under the reader prefix`() {
        val tags =
            listOf(
                ComicTags.PAGED,
                ComicTags.ZOOM_IN,
                ComicTags.ZOOM_OUT,
                ComicTags.END_BLOCK,
                ComicTags.NEXT_CARD,
                ComicTags.DIVIDER,
                ComicTags.PAGE_RETRY,
                ComicTags.FLASH,
                ComicTags.DIMMER,
            )
        assertEquals(tags.size, tags.toSet().size)
        assertTrue(tags.all { it.startsWith(ReaderTags.PREFIX) })
        assertTrue(tags.none { it in setOf(ReaderTags.STRIP, ReaderTags.FIRST_PAGE, ReaderTags.PULL_HINT) })
    }

    @Test
    fun `the body is tagged as the strip or the pager`() {
        assertEquals(ReaderTags.STRIP, ComicTags.body(strip = true))
        assertEquals(ComicTags.PAGED, ComicTags.body(strip = false))
    }

    @Test
    fun `the first page is tagged as such only once it has a picture`() {
        assertEquals("reader_page_0", ComicTags.page(0, decoded = false))
        assertEquals(ReaderTags.FIRST_PAGE, ComicTags.page(0, decoded = true))
        assertEquals("reader_page_7", ComicTags.page(7, decoded = true))
    }
}
