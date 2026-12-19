package moe.boundless.kmp.reader.sheets

import androidx.annotation.StringRes
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.reader.novel.MarksSort
import moe.boundless.core.model.reader.novel.MarksTab
import moe.boundless.kmp.R

/** The string resource of each enum the sheets name. */
internal object SheetStrings {
    /** The name of a thumbnail size. */
    @StringRes
    fun of(size: PageThumbSize): Int =
        when (size) {
            PageThumbSize.Small -> R.string.reader_sheets_size_small
            PageThumbSize.Medium -> R.string.reader_sheets_size_medium
            PageThumbSize.Large -> R.string.reader_sheets_size_large
        }

    /** The name of a thumbnail shape. */
    @StringRes
    fun of(aspect: PageThumbAspect): Int =
        when (aspect) {
            PageThumbAspect.Tall -> R.string.reader_sheets_shape_tall
            PageThumbAspect.Portrait -> R.string.reader_sheets_shape_portrait
            PageThumbAspect.Square -> R.string.reader_sheets_shape_square
        }

    /** The name of a chapter order. */
    @StringRes
    fun of(order: ChapterOrder): Int =
        when (order) {
            ChapterOrder.OldestFirst -> R.string.reader_sheets_order_oldest
            ChapterOrder.NewestFirst -> R.string.reader_sheets_order_newest
        }

    /** The name of a tab of the marks sheet. */
    @StringRes
    fun of(tab: MarksTab): Int =
        when (tab) {
            MarksTab.All -> R.string.reader_sheets_marks_tab_all
            MarksTab.Highlights -> R.string.reader_sheets_marks_tab_highlights
            MarksTab.Notes -> R.string.reader_sheets_marks_tab_notes
            MarksTab.Bookmarks -> R.string.reader_sheets_marks_tab_bookmarks
        }

    /** The name of how the marks sheet orders its rows. */
    @StringRes
    fun of(sort: MarksSort): Int =
        when (sort) {
            MarksSort.Chapter -> R.string.reader_sheets_marks_sort_chapter
            MarksSort.Time -> R.string.reader_sheets_marks_sort_time
        }

    /** The words of a row fact, for a screen reader. */
    @StringRes
    fun of(fact: RowFact): Int =
        when (fact) {
            RowFact.Current -> R.string.reader_sheets_row_current
            RowFact.Read -> R.string.reader_sheets_row_read
            RowFact.Unread -> R.string.reader_sheets_row_unread
            RowFact.Locked -> R.string.reader_sheets_row_locked
        }
}
