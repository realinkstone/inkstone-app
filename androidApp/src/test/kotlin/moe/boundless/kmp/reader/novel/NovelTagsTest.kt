package moe.boundless.kmp.reader.novel

import moe.boundless.kmp.reader.common.ReaderTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The benchmark module finds nodes by the fixed reader names, so the tags the novel adds must not touch them. */
class NovelTagsTest {
    @Test
    fun `the novel tags are the names the tests use`() {
        assertEquals("reader_novel_paged", NovelTags.PAGED)
        assertEquals("reader_novel_scroll", NovelTags.SCROLL)
        assertEquals("reader_novel_page_", NovelTags.PAGE_PREFIX)
        assertEquals("reader_novel_loading", NovelTags.LOADING)
        assertEquals("reader_novel_break", NovelTags.BREAK)
        assertEquals("reader_novel_flash", NovelTags.FLASH)
        assertEquals("reader_novel_dimmer", NovelTags.DIMMER)
    }

    @Test
    fun `the tags of one part are built from its name`() {
        assertEquals("reader_novel_page_3", NovelTags.page(3))
        assertEquals("reader_novel_paged", NovelTags.body(paged = true))
        assertEquals("reader_novel_scroll", NovelTags.body(paged = false))
    }

    @Test
    fun `no novel tag repeats and every one is under the reader prefix`() {
        val tags =
            listOf(
                NovelTags.PAGED,
                NovelTags.SCROLL,
                NovelTags.LOADING,
                NovelTags.FLASH,
                NovelTags.DIMMER,
            )
        assertEquals(tags.size, tags.toSet().size)
        assertTrue(tags.all { it.startsWith(ReaderTags.PREFIX) })
        assertTrue(tags.none { it in setOf(ReaderTags.NOVEL, ReaderTags.NOVEL_VIEWPORT, ReaderTags.STRIP, ReaderTags.SCRUBBER) })
    }
}
