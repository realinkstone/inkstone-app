package moe.boundless.kmp.reader.sheets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SheetRowRulesTest {
    @Test
    fun `the chapter on screen wins over a read check`() {
        assertEquals(RowMark.Current, SheetRowRules.mark(SheetFixtures.row(isCurrent = true, isRead = true)))
        assertEquals(RowMark.Read, SheetRowRules.mark(SheetFixtures.row(isRead = true)))
        assertEquals(RowMark.None, SheetRowRules.mark(SheetFixtures.row()))
    }

    @Test
    fun `a screen reader hears the current chapter first then read or unread then the lock`() {
        assertEquals(
            listOf(RowFact.Current, RowFact.Read, RowFact.Locked),
            SheetRowRules.facts(SheetFixtures.row(isCurrent = true, isRead = true, lockedCountdown = "2h")),
        )
        assertEquals(listOf(RowFact.Unread), SheetRowRules.facts(SheetFixtures.row()))
        assertEquals(listOf(RowFact.Read), SheetRowRules.facts(SheetFixtures.row(isRead = true)))
    }

    @Test
    fun `the line under the label runs number then date then group`() {
        val row = SheetFixtures.row(scanlator = "Team A")
        assertEquals("Ch. 5 · 3 days ago · Team A", SheetRowRules.metaLine(row, "Ch. 5", "3 days ago"))
        assertEquals("Ch. 5 · Team A", SheetRowRules.metaLine(row, "Ch. 5", null))
        assertEquals("Team A", SheetRowRules.metaLine(row, null, null))
    }

    @Test
    fun `a row with nothing to say has no line and a blank group is left out`() {
        assertNull(SheetRowRules.metaLine(SheetFixtures.row(), null, null))
        assertNull(SheetRowRules.metaLine(SheetFixtures.row(scanlator = "  "), null, ""))
        assertEquals("Ch. 1", SheetRowRules.metaLine(SheetFixtures.row(scanlator = " "), "Ch. 1", null))
    }

    @Test
    fun `a chapter without a number prints none`() {
        assertEquals("12.5", SheetRowRules.numberText(SheetFixtures.row(numberText = "12.5")))
        assertNull(SheetRowRules.numberText(SheetFixtures.row(numberText = "")))
        assertNull(SheetRowRules.numberText(SheetFixtures.row(numberText = "  ")))
    }

    @Test
    fun `only a read chapter that is not on screen is dimmed`() {
        assertEquals(true, SheetRowRules.dimmed(SheetFixtures.row(isRead = true)))
        assertEquals(false, SheetRowRules.dimmed(SheetFixtures.row(isRead = true, isCurrent = true)))
        assertEquals(false, SheetRowRules.dimmed(SheetFixtures.row()))
    }

    @Test
    fun `the list opens with a few rows above the current one`() {
        assertEquals(7, SheetRowRules.firstVisibleFor(currentRow = 10, rowCount = 40))
        assertEquals(0, SheetRowRules.firstVisibleFor(currentRow = 2, rowCount = 40))
        assertEquals(0, SheetRowRules.firstVisibleFor(currentRow = 0, rowCount = 40))
    }

    @Test
    fun `a hidden or missing current row leaves the list at the top`() {
        assertEquals(0, SheetRowRules.firstVisibleFor(currentRow = -1, rowCount = 40))
        assertEquals(0, SheetRowRules.firstVisibleFor(currentRow = 40, rowCount = 40))
        assertEquals(0, SheetRowRules.firstVisibleFor(currentRow = 3, rowCount = 0))
    }

    @Test
    fun `the count shows the total only when a filter narrows the list`() {
        assertEquals(SheetCount(40, null), SheetRowRules.count(shown = 40, total = 40, narrowed = false))
        assertEquals(SheetCount(12, 40), SheetRowRules.count(shown = 12, total = 40, narrowed = true))
        assertEquals(SheetCount(12, null), SheetRowRules.count(shown = 12, total = null, narrowed = true))
    }

    @Test
    fun `a total smaller than the rows shown is not believed`() {
        assertEquals(SheetCount(12, null), SheetRowRules.count(shown = 12, total = 5, narrowed = true))
    }

    @Test
    fun `the question names the place of the chapter when it is known`() {
        assertEquals(MarkQuestion("Chapter 3", 2, 10), SheetRowRules.markQuestion("Chapter 3", 2, 10))
        assertEquals(MarkQuestion("Chapter 3", null, null), SheetRowRules.markQuestion("Chapter 3", null, null))
    }

    @Test
    fun `a place outside the list is dropped from the question`() {
        assertEquals(MarkQuestion("Chapter 3", null, 10), SheetRowRules.markQuestion("Chapter 3", 12, 10))
        assertEquals(MarkQuestion("Chapter 3", null, 10), SheetRowRules.markQuestion("Chapter 3", -1, 10))
        assertEquals(MarkQuestion("Chapter 3", null, null), SheetRowRules.markQuestion("Chapter 3", 2, null))
    }
}
