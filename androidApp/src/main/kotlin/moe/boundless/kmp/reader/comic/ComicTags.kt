package moe.boundless.kmp.reader.comic

import moe.boundless.kmp.reader.common.ReaderTags

/**
 * The tag names of the comic body. The fixed reader names (the strip, the first page, a page) stay in `ReaderTags`; these are the
 * ones only the renderer draws. The benchmarks find nodes by the strings, so `ComicTagsTest` pins each one.
 */
internal object ComicTags {
    /** The paged body, the counterpart of `ReaderTags.STRIP`. */
    const val PAGED: String = ReaderTags.PREFIX + "paged"

    /** The plus button of the zoom pair. */
    const val ZOOM_IN: String = ReaderTags.PREFIX + "zoom_in"

    /** The minus button of the zoom pair. */
    const val ZOOM_OUT: String = ReaderTags.PREFIX + "zoom_out"

    /** The end of chapter block of a strip. */
    const val END_BLOCK: String = ReaderTags.PREFIX + "end_block"

    /** The Next card in the end block. */
    const val NEXT_CARD: String = ReaderTags.PREFIX + "next_card"

    /** The divider between two stitched chapters. */
    const val DIVIDER: String = ReaderTags.PREFIX + "strip_divider"

    /** The Retry button of a page that failed to load. */
    const val PAGE_RETRY: String = ReaderTags.PREFIX + "page_retry"

    /** The white or black wash of the e-ink flash. */
    const val FLASH: String = ReaderTags.PREFIX + "flash"

    /** The dimmer over the pages. */
    const val DIMMER: String = ReaderTags.PREFIX + "dimmer"

    /** The tag of the body that scrolls: the strip list or the pager. */
    fun body(strip: Boolean): String = if (strip) ReaderTags.STRIP else PAGED

    /**
     * The tag of a page picture. The first page of the chapter is the one the open benchmark waits for, and only once it has
     * produced a frame, so a placeholder never ends the span.
     */
    fun page(
        index: Int,
        decoded: Boolean,
    ): String = if (index == 0 && decoded) ReaderTags.FIRST_PAGE else ReaderTags.page(index)
}
