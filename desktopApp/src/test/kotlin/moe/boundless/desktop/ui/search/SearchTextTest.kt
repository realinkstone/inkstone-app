package moe.boundless.desktop.ui.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchTextTest {
    @Test
    fun `the hint names no source when none is asked, one, two or three`() {
        assertEquals("Search your sources", SearchText.hint(emptyList()))
        assertEquals("Search Alpha", SearchText.hint(listOf("Alpha")))
        assertEquals("Search Alpha and Beta", SearchText.hint(listOf("Alpha", "Beta")))
        assertEquals("Search Alpha, Beta, and Gamma", SearchText.hint(listOf("Alpha", "Beta", "Gamma")))
    }

    @Test
    fun `past three sources the hint counts the rest, so the field never lists thirty names`() {
        assertEquals("Search A, B, and 2 more", SearchText.hint(listOf("A", "B", "C", "D")))
        assertEquals("Search A, B, and 28 more", SearchText.hint(List(30) { ('A' + it % 26).toString() }))
    }

    @Test
    fun `no results is its own line and one result is singular`() {
        assertEquals("No results", SearchText.resultCount(0))
        assertEquals("1 result", SearchText.resultCount(1))
        assertEquals("2 results", SearchText.resultCount(2))
        assertEquals("40 results", SearchText.resultCount(40))
    }

    @Test
    fun `a chapter count is singular for one and plural for the rest, and says nothing for none or zero`() {
        assertEquals("1 chapter", SearchText.chapterCount(1))
        assertEquals("12 chapters", SearchText.chapterCount(12))
        assertNull(SearchText.chapterCount(null))
        assertNull(SearchText.chapterCount(0))
    }

    @Test
    fun `the wait names the sources that are out and counts the rest past three`() {
        assertEquals("Searching Alpha...", SearchText.searching(listOf("Alpha")))
        assertEquals("Searching Alpha, Beta, Gamma...", SearchText.searching(listOf("Alpha", "Beta", "Gamma")))
        assertEquals("Searching Alpha, Beta, and 2 more...", SearchText.searching(listOf("Alpha", "Beta", "Gamma", "Delta")))
    }

    @Test
    fun `the notices name the sources`() {
        assertEquals("Still searching: Alpha, Beta", SearchText.stillSearching(listOf("Alpha", "Beta")))
        assertEquals(
            "Alpha is unavailable right now, showing what's available from the rest.",
            SearchText.failureNotice(listOf("Alpha")),
        )
        assertEquals(
            "Alpha, Beta are unavailable right now, showing what's available from the rest.",
            SearchText.failureNotice(listOf("Alpha", "Beta")),
        )
    }

    @Test
    fun `the saved count says nothing saved then one search then many searches`() {
        assertEquals("Nothing saved", SearchText.savedCount(0))
        assertEquals("1 search saved", SearchText.savedCount(1))
        assertEquals("16 searches saved", SearchText.savedCount(16))
    }

    @Test
    fun `the summary has no line without results or sources still out`() {
        assertNull(SearchText.summary(0, 0, 0))
        assertEquals("1 source still out", SearchText.summary(0, 0, 1))
        assertEquals("5 results from 3 sources", SearchText.summary(5, 3, 0))
        assertEquals("1 result from 1 source · 2 sources still out", SearchText.summary(1, 1, 2))
    }
}
