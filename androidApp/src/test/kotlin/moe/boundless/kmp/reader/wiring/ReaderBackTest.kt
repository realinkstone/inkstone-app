package moe.boundless.kmp.reader.wiring

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderBackTest {
    @Test
    fun `with nothing in front back closes the reader`() {
        assertEquals(ReaderEvent.Close, ReaderBack.eventFor(ReaderUiState()))
    }

    @Test
    fun `a sheet is closed before the reader`() {
        val sheets = listOf(ReaderSheet.QuickSettings, ReaderSheet.JumpToPage(pageCount = 10, current = 1))

        for (sheet in sheets) {
            assertEquals(ReaderEvent.CloseSheet, ReaderBack.eventFor(ReaderUiState(sheet = sheet)), sheet.toString())
        }
    }

    @Test
    fun `the selection offer is declined by back`() {
        assertEquals(ReaderEvent.DeclineSelectionOffer, ReaderBack.eventFor(ReaderUiState(sheet = ReaderSheet.SelectionOffer)))
    }

    @Test
    fun `back closes one thing per press`() {
        val open = ReaderUiState(sheet = ReaderSheet.QuickSettings)
        val closed = open.copy(sheet = null)

        assertEquals(ReaderEvent.CloseSheet, ReaderBack.eventFor(open))
        assertEquals(ReaderEvent.Close, ReaderBack.eventFor(closed))
    }
}
