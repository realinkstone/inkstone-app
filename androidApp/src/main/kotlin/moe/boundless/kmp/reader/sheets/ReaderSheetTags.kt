package moe.boundless.kmp.reader.sheets

import moe.boundless.kmp.reader.common.ReaderTags

/** The tag names of the reader's sheets. `ReaderSheetTagsTest` pins each one, because the device checks find nodes by them. */
internal object ReaderSheetTags {
    /** Every sheet tag starts with this. */
    const val PREFIX: String = ReaderTags.PREFIX + "sheet_"

    /** The chapter sheet. */
    const val CHAPTERS: String = PREFIX + "chapters"

    /** The search field of the chapter sheet. */
    const val CHAPTERS_SEARCH: String = PREFIX + "chapters_search"

    /** The Hide Read switch beside the search field. */
    const val CHAPTERS_HIDE_READ: String = PREFIX + "chapters_hide_read"

    /** The chapter list. */
    const val CHAPTERS_LIST: String = PREFIX + "chapters_list"

    /** The empty list of a search with no hit. */
    const val CHAPTERS_EMPTY: String = PREFIX + "chapters_empty"

    /** The header button that switches between the chapters and their pages. */
    const val TAB_TOGGLE: String = PREFIX + "tab_toggle"

    /** The header button that opens the latest chapter. */
    const val JUMP_LATEST: String = PREFIX + "jump_latest"

    /** The header button that marks the chapters up to the one on screen read. */
    const val MARK_UP_TO: String = PREFIX + "mark_up_to"

    /** The header button that shows or hides the thumbnail options. */
    const val THUMB_OPTIONS: String = PREFIX + "thumb_options"

    /** The close button of a side sheet. */
    const val CLOSE: String = PREFIX + "close"

    /** The question before chapters are marked read. */
    const val MARK_DIALOG: String = PREFIX + "mark_dialog"

    /** The confirm button of that question. */
    const val MARK_CONFIRM: String = PREFIX + "mark_confirm"

    /** The menu of a long pressed chapter row. */
    const val ROW_MENU: String = PREFIX + "row_menu"

    /** The Pages tab. */
    const val PAGES: String = PREFIX + "pages"

    /** The previous chapter button of the stepper. */
    const val PAGES_PREVIOUS: String = PREFIX + "pages_previous"

    /** The next chapter button of the stepper. */
    const val PAGES_NEXT: String = PREFIX + "pages_next"

    /** The label of the stepper. */
    const val PAGES_POSITION: String = PREFIX + "pages_position"

    /** The thumbnail grid. */
    const val PAGES_GRID: String = PREFIX + "pages_grid"

    /** The progress of the Pages tab. */
    const val PAGES_LOADING: String = PREFIX + "pages_loading"

    /** The Pages tab of a chapter that is text. */
    const val PAGES_TEXT: String = PREFIX + "pages_text"

    /** The Pages tab of a chapter with no pages. */
    const val PAGES_EMPTY: String = PREFIX + "pages_empty"

    /** The Pages tab of a locked chapter. */
    const val PAGES_LOCKED: String = PREFIX + "pages_locked"

    /** The Pages tab that could not load. */
    const val PAGES_ERROR: String = PREFIX + "pages_error"

    /** The Retry button of that state. */
    const val PAGES_RETRY: String = PREFIX + "pages_retry"

    /** The Open button of the text state. */
    const val PAGES_OPEN: String = PREFIX + "pages_open"

    /** The quick settings sheet. */
    const val QUICK: String = PREFIX + "quick"

    /** Its All reading settings button. */
    const val QUICK_ALL: String = PREFIX + "quick_all"

    /** The jump to page dialog. */
    const val JUMP: String = PREFIX + "jump"

    /** Its number field. */
    const val JUMP_FIELD: String = PREFIX + "jump_field"

    /** Its slider. */
    const val JUMP_SLIDER: String = PREFIX + "jump_slider"

    /** Its Go button. */
    const val JUMP_GO: String = PREFIX + "jump_go"

    /** Its Cancel button. */
    const val JUMP_CANCEL: String = PREFIX + "jump_cancel"

    /** The page actions sheet. */
    const val ACTIONS: String = PREFIX + "actions"

    /** Its Reload Chapter row. */
    const val ACTIONS_RELOAD: String = PREFIX + "actions_reload"

    /** Its Jump to Page row. */
    const val ACTIONS_JUMP: String = PREFIX + "actions_jump"

    /** Its Share Page row, shown disabled. */
    const val ACTIONS_SHARE: String = PREFIX + "actions_share"
    const val ACTIONS_SAVE: String = PREFIX + "actions_save"
    const val NOVEL_TRANSLATION: String = PREFIX + "novel_translation"
    const val NOVEL_TRANSLATION_ORIGINAL: String = PREFIX + "novel_translation_original"
    const val NOVEL_TRANSLATION_DISPLAY: String = PREFIX + "novel_translation_display"
    const val NOVEL_TRANSLATION_AUTO: String = PREFIX + "novel_translation_auto"
    const val NOVEL_TRANSLATION_STOP: String = PREFIX + "novel_translation_stop"
    const val ACTIONS_TRANSLATE: String = PREFIX + "actions_translate"
    const val ACTIONS_ORIGINAL: String = PREFIX + "actions_original"
    const val ACTIONS_STOP_TRANSLATING: String = PREFIX + "actions_stop_translating"
    const val ACTIONS_TRANSLATE_CHAPTER: String = PREFIX + "actions_translate_chapter"

    /** The selection offer. */
    const val OFFER: String = PREFIX + "offer"

    /** Its Turn On button. */
    const val OFFER_ACCEPT: String = PREFIX + "offer_accept"

    /** Its Not Now button. */
    const val OFFER_DECLINE: String = PREFIX + "offer_decline"

    /** The Find bar. */
    const val FIND: String = PREFIX + "find"

    /** Its field. */
    const val FIND_FIELD: String = PREFIX + "find_field"

    /** Its count. */
    const val FIND_COUNT: String = PREFIX + "find_count"

    /** Its previous match button. */
    const val FIND_PREVIOUS: String = PREFIX + "find_previous"

    /** Its next match button. */
    const val FIND_NEXT: String = PREFIX + "find_next"

    /** Its close button. */
    const val FIND_CLOSE: String = PREFIX + "find_close"

    /** The marks sheet. */
    const val MARKS: String = PREFIX + "marks"

    /** Its By Chapter or Newest First switch. */
    const val MARKS_SORT: String = PREFIX + "marks_sort"

    /** Its search field. */
    const val MARKS_SEARCH: String = PREFIX + "marks_search"

    /** Its list. */
    const val MARKS_LIST: String = PREFIX + "marks_list"

    /** Its empty message. */
    const val MARKS_EMPTY: String = PREFIX + "marks_empty"

    /** `reader_sheet_chapter_<id>`, one chapter row. */
    fun chapter(chapterId: String): String = PREFIX + "chapter_" + chapterId

    /** `reader_sheet_page_<index>`, one thumbnail. */
    fun page(index: Int): String = PREFIX + "page_" + index

    /** `reader_sheet_size_<name>`, one thumbnail size. */
    fun size(name: String): String = PREFIX + "size_" + name

    /** `reader_sheet_shape_<name>`, one thumbnail shape. */
    fun shape(name: String): String = PREFIX + "shape_" + name

    /** `reader_sheet_marks_tab_<name>`, one tab of the marks sheet. */
    fun marksTab(name: String): String = PREFIX + "marks_tab_" + name

    /** `reader_sheet_mark_<id>`, one mark row. */
    fun mark(markId: String): String = PREFIX + "mark_" + markId

    /** `reader_sheet_mark_share_<id>`, the Share as Card button of a mark. */
    fun markShare(markId: String): String = PREFIX + "mark_share_" + markId

    /** `reader_sheet_mark_edit_<id>`, the edit button of a mark. */
    fun markEdit(markId: String): String = PREFIX + "mark_edit_" + markId

    /** `reader_sheet_mark_delete_<id>`, the delete button of a mark. */
    fun markDelete(markId: String): String = PREFIX + "mark_delete_" + markId
}
