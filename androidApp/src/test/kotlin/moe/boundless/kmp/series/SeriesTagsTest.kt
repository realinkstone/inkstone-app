package moe.boundless.kmp.series

import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tests and benchmarks find nodes by these strings, so a rename must fail here first. */
class SeriesTagsTest {
    private fun constants(): Map<String, String> =
        SeriesTags::class.java.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .associate { it.name to it.get(null) as String }

    @Test
    fun `the page tags are the names tests use`() {
        assertEquals("series_back", SeriesTags.BACK)
        assertEquals("series_cover", SeriesTags.COVER)
        assertEquals("series_info_pane", SeriesTags.INFO_PANE)
        assertEquals("series_synopsis_toggle", SeriesTags.SYNOPSIS_TOGGLE)
        assertEquals("series_tags_toggle", SeriesTags.TAGS_TOGGLE)
        assertEquals("series_unavailable", SeriesTags.UNAVAILABLE)
        assertEquals("series_blocked", SeriesTags.BLOCKED)
    }

    @Test
    fun `the chapters header tags are the names tests use`() {
        assertEquals("series_chapters_header", SeriesTags.CHAPTERS_HEADER)
        assertEquals("series_sort", SeriesTags.SORT)
        assertEquals("series_search_toggle", SeriesTags.SEARCH_TOGGLE)
        assertEquals("series_search_close", SeriesTags.SEARCH_CLOSE)
        assertEquals("series_search_field", SeriesTags.SEARCH_FIELD)
        assertEquals("series_search_clear", SeriesTags.SEARCH_CLEAR)
        assertEquals("series_filter", SeriesTags.FILTER)
    }

    @Test
    fun `the filter sheet tags are the names tests use`() {
        assertEquals("series_filter_sheet", SeriesTags.FILTER_SHEET)
        assertEquals("series_group_all", SeriesTags.GROUP_ALL)
        assertEquals("series_hide_read", SeriesTags.HIDE_READ)
        assertEquals("series_merge_duplicates", SeriesTags.MERGE_DUPLICATES)
        assertEquals("series_newest_first", SeriesTags.NEWEST_FIRST)
        assertEquals("series_group_Alpha", SeriesTags.group("Alpha"))
    }

    @Test
    fun `a chip of each group has its own tag`() {
        assertTrue(SeriesTags.group("Alpha") != SeriesTags.group("Beta"))
    }

    @Test
    fun `the heart and the overflow menu tags are the names tests use`() {
        assertEquals("series_heart", SeriesTags.HEART)
        assertEquals("series_more", SeriesTags.MORE)
        assertEquals("series_menu", SeriesTags.MENU)
        assertEquals("series_menu_categories", SeriesTags.MENU_CATEGORIES)
        assertEquals("series_menu_mark_all_read", SeriesTags.MENU_MARK_ALL_READ)
        assertEquals("series_menu_mark_all_unread", SeriesTags.MENU_MARK_ALL_UNREAD)
    }

    @Test
    fun `the dialog and row menu tags are the names tests use`() {
        assertEquals("series_bulk_dialog", SeriesTags.BULK_DIALOG)
        assertEquals("series_bulk_confirm", SeriesTags.BULK_CONFIRM)
        assertEquals("series_bulk_cancel", SeriesTags.BULK_CANCEL)
        assertEquals("series_row_menu", SeriesTags.ROW_MENU)
        assertEquals("series_row_menu_mark_read", SeriesTags.ROW_MENU_MARK_READ)
        assertEquals("series_row_menu_mark_unread", SeriesTags.ROW_MENU_MARK_UNREAD)
        assertEquals("series_row_menu_mark_up_to", SeriesTags.ROW_MENU_MARK_UP_TO)
        assertEquals("series_question_dialog", SeriesTags.QUESTION_DIALOG)
        assertEquals("series_question_list", SeriesTags.QUESTION_LIST)
        assertEquals("series_question_cancel", SeriesTags.QUESTION_CANCEL)
    }

    @Test
    fun `a chapter has its own bar and its own choice`() {
        assertEquals("series_progress_c7", SeriesTags.chapterProgress("c7"))
        assertEquals("series_question_choice_c7", SeriesTags.questionChoice("c7"))
        assertTrue(SeriesTags.chapterProgress("c1") != SeriesTags.chapterProgress("c2"))
        assertTrue(SeriesTags.questionChoice("c1") != SeriesTags.questionChoice("c2"))
    }

    @Test
    fun `no two constants share a value`() {
        val values = constants().values.toList()
        assertTrue(values.size >= 34, "found only ${values.size} constants")
        val repeated = values.groupBy { it }.filterValues { it.size > 1 }.keys
        assertTrue(repeated.isEmpty(), "tags used twice: $repeated")
    }

    @Test
    fun `every constant starts with the series prefix`() {
        val stray = constants().filterValues { !it.startsWith("series_") }
        assertTrue(stray.isEmpty(), "tags without the prefix: $stray")
    }

    @Test
    fun `a built tag never equals a constant`() {
        val fixed = constants().values.toSet()
        val built =
            listOf("all", "list", "dialog", "c1").flatMap { id ->
                listOf(SeriesTags.group(id), SeriesTags.chapterProgress(id), SeriesTags.questionChoice(id))
            }
        // The one pair that meets is the group named all, which is the existing GROUP_ALL by design.
        val clashes = built.filter { it in fixed } - SeriesTags.GROUP_ALL
        assertTrue(clashes.isEmpty(), "built tags that equal a constant: $clashes")
    }

    @Test
    fun `the benchmark tags are not reused`() {
        val benchmark = listOf("series_chapters", "continue_button")
        assertTrue(constants().values.none { it in benchmark })
        assertTrue(SeriesTags.chapterProgress("x") !in benchmark)
    }
}
