package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.SpreadCell
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter

/**
 * One cell of a paged layout. It holds one page, two pages side by side (a dual page spread), or one half of a wide page that was
 * split; the pager, the reports and the commands count cells.
 */
internal data class PagedCell(
    val chapterId: String,
    val pages: List<Int>,
    /** The picture of each page of the cell, in the same order. */
    val refs: List<ImageRef>,
    /** The half of the page this cell shows, for a wide page that was split. */
    val half: PageHalf = PageHalf.Whole,
) : ComicRow {
    override val key: String get() = "c:$chapterId:${pages.first()}:${half.name}"

    /** Two pages meeting at the spine. */
    val isSpread: Boolean get() = pages.size == 2

    /** The page the cell reports. */
    val firstPage: Int get() = pages.first()
}

/** The cells of a paged comic and the places in them. */
internal object PagedCells {
    /**
     * The chapter a paged layout shows. Paging has no stitching, so a book of several chapters (a strip that just switched to pages)
     * shows the chapter of the landing, then [preferred] (the one that was in view), then the first.
     */
    fun chapterOf(
        book: ComicBook,
        preferred: String? = null,
    ): ComicChapter? =
        book.landing?.chapterId?.let { id -> book.chapters.firstOrNull { it.chapterId == id } }
            ?: preferred?.let { id -> book.chapters.firstOrNull { it.chapterId == id } }
            ?: book.chapters.firstOrNull()

    /** One cell per page of [chapter], or the cells of [plan] when the layout pairs or splits pages. */
    fun of(
        chapter: ComicChapter?,
        plan: List<SpreadCell>? = null,
    ): List<PagedCell> {
        chapter ?: return emptyList()
        val shape = plan ?: chapter.pages.indices.map { SpreadCell(listOf(it)) }
        return shape.map { cell -> PagedCell(chapter.chapterId, cell.pages, cell.pages.map { chapter.pages[it] }, cell.half) }
    }

    /** The cell that holds [page], or the nearest one for a page out of range, or 0 when there are no cells. */
    fun cellOfPage(
        cells: List<PagedCell>,
        page: Int,
    ): Int {
        if (cells.isEmpty()) return 0
        val found = cells.indexOfFirst { page in it.pages }
        return if (found >= 0) found else page.coerceIn(0, cells.lastIndex)
    }
}
