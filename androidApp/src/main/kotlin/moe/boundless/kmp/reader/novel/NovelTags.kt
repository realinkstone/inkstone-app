package moe.boundless.kmp.reader.novel

import moe.boundless.kmp.reader.common.ReaderTags

/**
 * The tag names of the novel body and its editors. The fixed reader names (the body and the viewport) stay in [ReaderTags], where the
 * benchmarks find them; these are the ones only the novel draws. `NovelTagsTest` pins each one.
 */
internal object NovelTags {
    /** The paged body, the counterpart of the scrolling one. */
    const val PAGED: String = ReaderTags.PREFIX + "novel_paged"

    /** The scrolling body. */
    const val SCROLL: String = ReaderTags.PREFIX + "novel_scroll"

    /** `reader_novel_page_<index>`, one page view of the paged body. */
    const val PAGE_PREFIX: String = ReaderTags.PREFIX + "novel_page_"

    /** The spinner shown while the first pagination runs. */
    const val LOADING: String = ReaderTags.PREFIX + "novel_loading"

    /** The card at the end of a scrolling chapter with Previous and Next. */
    const val BREAK: String = ReaderTags.PREFIX + "novel_break"

    /** The wash of the e-ink flash. */
    const val FLASH: String = ReaderTags.PREFIX + "novel_flash"

    /** The dimmer over the page. */
    const val DIMMER: String = ReaderTags.PREFIX + "novel_dimmer"

    /** The tag of the page view at [index]. */
    fun page(index: Int): String = PAGE_PREFIX + index

    /** The tag of the body that scrolls: the scrolling list or the pager. */
    fun body(paged: Boolean): String = if (paged) PAGED else SCROLL
}
