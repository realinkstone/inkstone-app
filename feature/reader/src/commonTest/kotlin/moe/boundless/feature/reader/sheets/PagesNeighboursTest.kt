package moe.boundless.feature.reader.sheets

import moe.boundless.feature.reader.sheets.pages.PagesNeighbours
import moe.boundless.feature.reader.sheets.pages.PagesStepper
import kotlin.test.Test
import kotlin.test.assertEquals

/** The stepper of the Pages tab over the places the sheet lists. */
class PagesNeighboursTest {
    @Test
    fun `the first listed chapter has a next and no previous`() {
        assertEquals(PagesStepper(position = 1, count = 3, previous = null, next = 1), PagesNeighbours.of(listOf(0, 1, 2), at = 0))
    }

    @Test
    fun `a middle chapter has both neighbours`() {
        assertEquals(PagesStepper(position = 2, count = 3, previous = 0, next = 2), PagesNeighbours.of(listOf(0, 1, 2), at = 1))
    }

    @Test
    fun `the last listed chapter has a previous and no next`() {
        assertEquals(PagesStepper(position = 3, count = 3, previous = 1, next = null), PagesNeighbours.of(listOf(0, 1, 2), at = 2))
    }

    @Test
    fun `a chapter that merging left out counts the places up to it`() {
        // Places 0, 2 and 3 are listed; the tab is on place 1.
        assertEquals(PagesStepper(position = 1, count = 3, previous = 0, next = 2), PagesNeighbours.of(listOf(0, 2, 3), at = 1))
    }

    @Test
    fun `a single chapter has no neighbours`() {
        assertEquals(PagesStepper(position = 1, count = 1, previous = null, next = null), PagesNeighbours.of(listOf(0), at = 0))
    }

    @Test
    fun `nothing is listed`() {
        assertEquals(PagesStepper(position = 0, count = 0, previous = null, next = null), PagesNeighbours.of(emptyList(), at = 0))
    }
}
