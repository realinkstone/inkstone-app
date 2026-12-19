package moe.boundless.kmp.reader.sheets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The device checks find nodes by these strings, so a rename must fail here first. */
class ReaderSheetTagsTest {
    @Test
    fun `the fixed tags keep their names`() {
        val fixed =
            listOf(
                ReaderSheetTags.CHAPTERS to "reader_sheet_chapters",
                ReaderSheetTags.CHAPTERS_SEARCH to "reader_sheet_chapters_search",
                ReaderSheetTags.CHAPTERS_HIDE_READ to "reader_sheet_chapters_hide_read",
                ReaderSheetTags.CHAPTERS_LIST to "reader_sheet_chapters_list",
                ReaderSheetTags.CHAPTERS_EMPTY to "reader_sheet_chapters_empty",
                ReaderSheetTags.TAB_TOGGLE to "reader_sheet_tab_toggle",
                ReaderSheetTags.JUMP_LATEST to "reader_sheet_jump_latest",
                ReaderSheetTags.MARK_UP_TO to "reader_sheet_mark_up_to",
                ReaderSheetTags.THUMB_OPTIONS to "reader_sheet_thumb_options",
                ReaderSheetTags.CLOSE to "reader_sheet_close",
                ReaderSheetTags.MARK_DIALOG to "reader_sheet_mark_dialog",
                ReaderSheetTags.MARK_CONFIRM to "reader_sheet_mark_confirm",
                ReaderSheetTags.ROW_MENU to "reader_sheet_row_menu",
                ReaderSheetTags.PAGES to "reader_sheet_pages",
                ReaderSheetTags.PAGES_PREVIOUS to "reader_sheet_pages_previous",
                ReaderSheetTags.PAGES_NEXT to "reader_sheet_pages_next",
                ReaderSheetTags.PAGES_POSITION to "reader_sheet_pages_position",
                ReaderSheetTags.PAGES_GRID to "reader_sheet_pages_grid",
                ReaderSheetTags.PAGES_LOADING to "reader_sheet_pages_loading",
                ReaderSheetTags.PAGES_TEXT to "reader_sheet_pages_text",
                ReaderSheetTags.PAGES_EMPTY to "reader_sheet_pages_empty",
                ReaderSheetTags.PAGES_LOCKED to "reader_sheet_pages_locked",
                ReaderSheetTags.PAGES_ERROR to "reader_sheet_pages_error",
                ReaderSheetTags.PAGES_RETRY to "reader_sheet_pages_retry",
                ReaderSheetTags.PAGES_OPEN to "reader_sheet_pages_open",
                ReaderSheetTags.QUICK to "reader_sheet_quick",
                ReaderSheetTags.QUICK_ALL to "reader_sheet_quick_all",
                ReaderSheetTags.JUMP to "reader_sheet_jump",
                ReaderSheetTags.JUMP_FIELD to "reader_sheet_jump_field",
                ReaderSheetTags.JUMP_SLIDER to "reader_sheet_jump_slider",
                ReaderSheetTags.JUMP_GO to "reader_sheet_jump_go",
                ReaderSheetTags.JUMP_CANCEL to "reader_sheet_jump_cancel",
                ReaderSheetTags.ACTIONS to "reader_sheet_actions",
                ReaderSheetTags.ACTIONS_RELOAD to "reader_sheet_actions_reload",
                ReaderSheetTags.ACTIONS_JUMP to "reader_sheet_actions_jump",
                ReaderSheetTags.ACTIONS_SHARE to "reader_sheet_actions_share",
                ReaderSheetTags.OFFER to "reader_sheet_offer",
                ReaderSheetTags.OFFER_ACCEPT to "reader_sheet_offer_accept",
                ReaderSheetTags.OFFER_DECLINE to "reader_sheet_offer_decline",
                ReaderSheetTags.FIND to "reader_sheet_find",
                ReaderSheetTags.FIND_FIELD to "reader_sheet_find_field",
                ReaderSheetTags.FIND_COUNT to "reader_sheet_find_count",
                ReaderSheetTags.FIND_PREVIOUS to "reader_sheet_find_previous",
                ReaderSheetTags.FIND_NEXT to "reader_sheet_find_next",
                ReaderSheetTags.FIND_CLOSE to "reader_sheet_find_close",
                ReaderSheetTags.MARKS to "reader_sheet_marks",
                ReaderSheetTags.MARKS_SORT to "reader_sheet_marks_sort",
                ReaderSheetTags.MARKS_SEARCH to "reader_sheet_marks_search",
                ReaderSheetTags.MARKS_LIST to "reader_sheet_marks_list",
                ReaderSheetTags.MARKS_EMPTY to "reader_sheet_marks_empty",
            )

        fixed.forEach { (tag, name) -> assertEquals(name, tag) }
        assertEquals(fixed.size, fixed.map { it.first }.toSet().size)
    }

    @Test
    fun `the built tags keep their shape`() {
        assertEquals("reader_sheet_chapter_c7", ReaderSheetTags.chapter("c7"))
        assertEquals("reader_sheet_page_12", ReaderSheetTags.page(12))
        assertEquals("reader_sheet_size_Medium", ReaderSheetTags.size("Medium"))
        assertEquals("reader_sheet_shape_Tall", ReaderSheetTags.shape("Tall"))
        assertEquals("reader_sheet_marks_tab_Notes", ReaderSheetTags.marksTab("Notes"))
        assertEquals("reader_sheet_mark_m1", ReaderSheetTags.mark("m1"))
        assertEquals("reader_sheet_mark_share_m1", ReaderSheetTags.markShare("m1"))
        assertEquals("reader_sheet_mark_edit_m1", ReaderSheetTags.markEdit("m1"))
        assertEquals("reader_sheet_mark_delete_m1", ReaderSheetTags.markDelete("m1"))
    }

    @Test
    fun `every sheet tag sits under the reader prefix`() {
        assertTrue(ReaderSheetTags.PREFIX.startsWith("reader_"))
        assertTrue(ReaderSheetTags.CHAPTERS.startsWith(ReaderSheetTags.PREFIX))
        assertTrue(ReaderSheetTags.page(0).startsWith(ReaderSheetTags.PREFIX))
    }
}
