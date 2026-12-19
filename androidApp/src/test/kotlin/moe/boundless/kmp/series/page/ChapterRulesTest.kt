package moe.boundless.kmp.series.page

import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.series.ChapterFilters
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.kmp.R
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The chapter list rules the view applies. The ports of `series_chapter_list_filter_test` that are about the sheet and the header. */
class ChapterRulesTest {
    private fun row(id: String) = ChapterRow(id, "Chapter $id", id, null, null, null, false, null, false)

    // The count in the header

    @Test
    fun `all chapters shown is a plain count`() {
        assertEquals(ChapterCountText.All(30), chapterCountText(shown = 30, total = 30))
    }

    @Test
    fun `hide read shows the filtered count`() {
        // The Dart case: 11 of 30 read, Hide Read Chapters on, "19 of 30".
        assertEquals(ChapterCountText.Filtered(shown = 19, total = 30), chapterCountText(shown = 19, total = 30))
    }

    @Test
    fun `a search that matches one chapter shows one of thirty`() {
        assertEquals(ChapterCountText.Filtered(shown = 1, total = 30), chapterCountText(shown = 1, total = 30))
    }

    @Test
    fun `a search that matches nothing shows none of the total`() {
        assertEquals(ChapterCountText.Filtered(shown = 0, total = 30), chapterCountText(shown = 0, total = 30))
    }

    @Test
    fun `a source that listed nothing has no count to show`() {
        assertEquals(ChapterCountText.None, chapterCountText(shown = 0, total = 0))
    }

    // The header model

    @Test
    fun `the header follows the list and the filters`() {
        val chapters =
            ChapterListState(rows = listOf(row("1"), row("2")), total = 5, isLoading = true, isFillingDates = true, canSort = true)
        val model = chaptersHeaderModel(chapters, ChapterFilters(hideRead = true, sort = ChapterSort.OldestFirst))
        assertEquals(ChapterCountText.Filtered(2, 5), model.count)
        assertTrue(model.canSort)
        assertFalse(model.newestFirst)
        assertTrue(model.narrowing)
        assertTrue(model.fillingDates)
        assertTrue(model.loadingRows)
    }

    @Test
    fun `the header carries the time left line when there is one`() {
        assertEquals("About 3h left", chaptersHeaderModel(ChapterListState(), ChapterFilters(), timeLeft = "About 3h left").timeLeft)
        assertNull(chaptersHeaderModel(ChapterListState(), ChapterFilters()).timeLeft)
    }

    @Test
    fun `a list on its way with no rows yet is not a reload over rows`() {
        val model = chaptersHeaderModel(ChapterListState(isLoading = true), ChapterFilters())
        assertFalse(model.loadingRows)
    }

    @Test
    fun `the order alone does not count as a filter`() {
        val model = chaptersHeaderModel(ChapterListState(total = 3), ChapterFilters(sort = ChapterSort.OldestFirst))
        assertFalse(model.narrowing)
    }

    @Test
    fun `a novel header has no sort button`() {
        assertFalse(chaptersHeaderModel(ChapterListState(canSort = false), ChapterFilters()).canSort)
    }

    // The sheet

    @Test
    fun `group chips appear only with two or more groups`() {
        assertFalse(filterSections(ChapterListState(scanlators = emptyList())).groups)
        assertFalse(filterSections(ChapterListState(scanlators = listOf("Alpha"))).groups)
        assertTrue(filterSections(ChapterListState(scanlators = listOf("Alpha", "Beta"))).groups)
    }

    @Test
    fun `merge appears only when it would remove something`() {
        assertFalse(filterSections(ChapterListState(hasDuplicates = false)).merge)
        assertTrue(filterSections(ChapterListState(hasDuplicates = true)).merge)
    }

    @Test
    fun `a novel list has no newest first switch`() {
        assertFalse(filterSections(ChapterListState(canSort = false)).sort)
        assertTrue(filterSections(ChapterListState(canSort = true)).sort)
    }

    @Test
    fun `the sort button flips to the other order`() {
        assertEquals(ChapterSort.OldestFirst, ChapterSort.NewestFirst.flipped())
        assertEquals(ChapterSort.NewestFirst, ChapterSort.OldestFirst.flipped())
    }

    // The Continue button and the details items

    @Test
    fun `a reader who has started sees Continue and a new reader Start reading`() {
        assertEquals(R.string.series_continue_with, ResumeAction("c5", "Chapter 5", isContinue = true).labelRes())
        assertEquals(R.string.series_start_with, ResumeAction("c1", "Chapter 1", isContinue = false).labelRes())
    }

    @Test
    fun `the details are one item without a Continue button and two with it`() {
        assertEquals(1, infoItemCount(null))
        assertEquals(2, infoItemCount(ResumeAction("c1", "Chapter 1", isContinue = false)))
    }

    @Test
    fun `each medium says its own word`() {
        assertEquals(R.string.series_medium_comics, SourceMedium.Comics.seriesLabelRes())
        assertEquals(R.string.series_medium_novel, SourceMedium.Novel.seriesLabelRes())
        assertEquals(R.string.series_medium_both, SourceMedium.Both.seriesLabelRes())
    }

    // The line under a chapter name

    @Test
    fun `the parts that are there are joined with a middle dot`() {
        assertEquals("Ch. 12 · Vol. 2 · Alpha Group · 3 days ago", metaLine("Ch. 12", "Vol. 2", "Alpha Group", "3 days ago"))
    }

    @Test
    fun `missing and blank parts are left out`() {
        assertEquals("Ch. 12 · 3 days ago", metaLine("Ch. 12", null, "  ", "3 days ago"))
        assertEquals("Alpha Group", metaLine(null, null, "Alpha Group", null))
    }

    @Test
    fun `a line with no parts is nothing`() {
        assertNull(metaLine(null, "", "   "))
        assertNull(metaLine())
    }

    // The keys

    @Test
    fun `the fixed items have keys that no chapter id can equal`() {
        val keys = listOf<Any>(KEY_HEADER, KEY_RESUME, KEY_CHAPTERS_HEADER, KEY_CHAPTER_STATE)
        assertEquals(keys.size, keys.toSet().size)
        for (key in keys) assertNotEquals(key, key.toString())
    }

    // The score

    @Test
    fun `a score is written with one decimal`() {
        assertEquals("8.3", scoreText(8.3, Locale.US))
        assertEquals("8.0", scoreText(8.0, Locale.US))
        assertEquals("10.0", scoreText(10.0, Locale.US))
    }

    @Test
    fun `a score is rounded not cut`() {
        assertEquals("8.4", scoreText(8.36, Locale.US))
        assertEquals("8.3", scoreText(8.34, Locale.US))
    }

    @Test
    fun `a score follows the number format of the locale`() {
        assertEquals("8,3", scoreText(8.3, Locale.GERMANY))
    }

    // The actions

    @Test
    fun `each action sends its own event`() {
        val sent = mutableListOf<SeriesEvent>()
        val actions = SeriesActions { sent += it }
        actions.retry()
        actions.refresh()
        actions.toggleSynopsis()
        actions.revealCover()
        actions.resume()
        actions.clearFilters()
        actions.openChapter("c7")
        actions.setSort(ChapterSort.OldestFirst)
        actions.search("12")
        actions.selectGroup("Beta")
        actions.selectGroup(null)
        actions.setHideRead(true)
        actions.setMergeDuplicates(true)
        assertEquals(
            listOf(
                SeriesEvent.Retry,
                SeriesEvent.Refresh,
                SeriesEvent.ToggleSynopsis,
                SeriesEvent.RevealCover,
                SeriesEvent.Resume,
                SeriesEvent.ClearChapterFilters,
                SeriesEvent.OpenChapter("c7"),
                SeriesEvent.SetSort(ChapterSort.OldestFirst),
                SeriesEvent.SearchChapters("12"),
                SeriesEvent.SelectScanlator("Beta"),
                SeriesEvent.SelectScanlator(null),
                SeriesEvent.SetHideRead(true),
                SeriesEvent.SetMergeDuplicates(true),
            ),
            sent,
        )
    }

    @Test
    fun `clear filters sends the event that empties the search and the group`() {
        val sent = mutableListOf<SeriesEvent>()
        SeriesActions { sent += it }.clearFilters()
        assertEquals(listOf<SeriesEvent>(SeriesEvent.ClearChapterFilters), sent)
    }
}
