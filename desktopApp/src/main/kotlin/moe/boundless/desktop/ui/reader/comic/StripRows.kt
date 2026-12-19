package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.feature.reader.ComicBook

/** A row of the recycler, a strip row or a paged cell, with the identity the list diff compares. */
internal interface ComicRow {
    /** A stable identity: it names the chapter and the page, so a stitched chapter changes nothing above it. */
    val key: String
}

/** One row of the long strip: a page, the divider between two stitched chapters, or the end of the last chapter. */
internal sealed interface StripRow : ComicRow {
    /** The chapter the row belongs to. A divider belongs to the chapter it ends. */
    val chapterId: String

    /** The chapter's place in the book. */
    val chapterIndex: Int

    /** A page picture. [page] counts from 0 inside its chapter. */
    data class Page(
        override val chapterId: String,
        override val chapterIndex: Int,
        val page: Int,
        val ref: ImageRef,
    ) : StripRow {
        override val key: String = StripRow.pageKey(chapterId, page)
    }

    /** "End of X. Now: Y." between two chapters of Infinite Scroll. */
    data class Divider(
        override val chapterId: String,
        override val chapterIndex: Int,
        val ended: String,
        val next: String,
    ) : StripRow {
        override val key: String = "d:$chapterId"
    }

    /** The end of the last loaded chapter: its name, the Next card or End of series, and the pull prompt. */
    data class End(
        override val chapterId: String,
        override val chapterIndex: Int,
        val label: String,
        val nextLabel: String?,
        val endsSeries: Boolean,
    ) : StripRow {
        override val key: String = "e:$chapterId"
    }

    /** The view type of a row, for the adapter, and the key of a page. */
    companion object {
        /** The key of page [page] of [chapterId], which the learned sizes and the decoded set are filed under too. */
        fun pageKey(
            chapterId: String,
            page: Int,
        ): String = "p:$chapterId:$page"

        const val TYPE_PAGE: Int = 0
        const val TYPE_DIVIDER: Int = 1
        const val TYPE_END: Int = 2
    }
}

/** The view type of this row. */
internal val StripRow.type: Int
    get() =
        when (this) {
            is StripRow.Page -> StripRow.TYPE_PAGE
            is StripRow.Divider -> StripRow.TYPE_DIVIDER
            is StripRow.End -> StripRow.TYPE_END
        }

/** Turns the pages of a book into the rows of a strip and finds places in them. */
internal object StripRows {
    /**
     * The rows of [book]: every chapter's pages back to back, a divider after each chapter but the last (when Always Show Chapter
     * Transition is on), and the end block after the last.
     */
    fun of(
        book: ComicBook,
        settings: ComicReaderSettings,
    ): List<StripRow> {
        val chapters = book.chapters
        val rows = ArrayList<StripRow>(chapters.sumOf { it.pages.size + 1 })
        chapters.forEachIndexed { index, chapter ->
            chapter.pages.forEachIndexed { page, ref -> rows += StripRow.Page(chapter.chapterId, index, page, ref) }
            if (index == chapters.lastIndex) {
                rows += StripRow.End(chapter.chapterId, index, chapter.label, chapter.nextLabel, chapter.endsSeries)
            } else if (settings.alwaysShowChapterTransition) {
                rows += StripRow.Divider(chapter.chapterId, index, chapter.label, chapters[index + 1].label)
            }
        }
        return rows
    }

    /** The row of [page] of [chapterId], or the first row of the chapter when the page is out of range, or -1 for an unknown chapter. */
    fun indexOfPage(
        rows: List<StripRow>,
        chapterId: String,
        page: Int,
    ): Int {
        var first = -1
        for (i in rows.indices) {
            val row = rows[i]
            if (row.chapterId != chapterId) continue
            if (first < 0) first = i
            if (row is StripRow.Page && row.page == page) return i
        }
        return first
    }

    /** The row each chapter starts at, in book order. A chapter with no rows is not in the list. */
    fun chapterStarts(rows: List<StripRow>): List<Int> {
        val starts = ArrayList<Int>()
        var chapter = -1
        for (i in rows.indices) {
            if (rows[i].chapterIndex != chapter) {
                chapter = rows[i].chapterIndex
                starts += i
            }
        }
        return starts
    }

    /** The page the row at [index] stands for: itself for a page, the last page of the chapter for a divider or the end block. */
    fun pageAt(
        rows: List<StripRow>,
        index: Int,
    ): Int {
        if (rows.isEmpty()) return 0
        var i = index.coerceIn(0, rows.lastIndex)
        while (i >= 0) {
            val row = rows[i]
            if (row is StripRow.Page) return row.page
            i -= 1
        }
        return 0
    }

    /** How many pages [chapterId] has among [rows]. */
    fun pageCount(
        rows: List<StripRow>,
        chapterId: String,
    ): Int = rows.count { it is StripRow.Page && it.chapterId == chapterId }
}
