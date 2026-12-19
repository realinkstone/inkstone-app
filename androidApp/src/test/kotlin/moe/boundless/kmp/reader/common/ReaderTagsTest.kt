package moe.boundless.kmp.reader.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The benchmark module finds nodes by these exact strings, so a rename must fail here first. */
class ReaderTagsTest {
    @Test
    fun `the fixed tags are the names the benchmarks use`() {
        assertEquals("reader_screen", ReaderTags.SCREEN)
        assertEquals("reader_first_page", ReaderTags.FIRST_PAGE)
        assertEquals("reader_strip", ReaderTags.STRIP)
        assertEquals("reader_page_", ReaderTags.PAGE_PREFIX)
        assertEquals("reader_novel", ReaderTags.NOVEL)
        assertEquals("reader_novel_viewport", ReaderTags.NOVEL_VIEWPORT)
        assertEquals("reader_scrubber", ReaderTags.SCRUBBER)
        assertEquals("reader_close", ReaderTags.CLOSE)
        assertEquals("reader_pull_hint", ReaderTags.PULL_HINT)
    }

    @Test
    fun `the page tag carries its index`() {
        assertEquals("reader_page_0", ReaderTags.page(0))
        assertEquals("reader_page_199", ReaderTags.page(199))
    }

    @Test
    fun `the helper builds names under the reader prefix`() {
        assertEquals("reader_chrome", ReaderTags.of("chrome"))
        assertEquals("reader_sheet_pages", ReaderTags.of("sheet", "pages"))
    }

    @Test
    fun `no fixed tag repeats and every one is under the prefix`() {
        val tags =
            listOf(
                ReaderTags.SCREEN,
                ReaderTags.FIRST_PAGE,
                ReaderTags.STRIP,
                ReaderTags.PAGE_PREFIX,
                ReaderTags.NOVEL,
                ReaderTags.NOVEL_VIEWPORT,
                ReaderTags.SCRUBBER,
                ReaderTags.CLOSE,
                ReaderTags.PULL_HINT,
            )
        assertEquals(tags.size, tags.toSet().size)
        assertTrue(tags.all { it.startsWith(ReaderTags.PREFIX) })
    }
}
