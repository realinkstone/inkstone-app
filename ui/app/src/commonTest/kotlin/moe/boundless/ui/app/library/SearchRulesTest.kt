package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchRulesTest {
    @Test
    fun `new text is sent trimmed`() {
        assertEquals(LibraryEvent.Search("dragon"), SearchRules.eventFor("  dragon ", current = ""))
    }

    @Test
    fun `text the holder already searches for is not sent again`() {
        assertNull(SearchRules.eventFor("dragon", current = "dragon"))
    }

    @Test
    fun `surrounding spaces make no difference to what counts as the same`() {
        assertNull(SearchRules.eventFor("dragon ", current = " dragon"))
    }

    @Test
    fun `clearing the field clears the search`() {
        assertEquals(LibraryEvent.Search(""), SearchRules.eventFor("", current = "dragon"))
    }

    @Test
    fun `a field of spaces clears the search too`() {
        assertEquals(LibraryEvent.Search(""), SearchRules.eventFor("   ", current = "dragon"))
    }

    @Test
    fun `typed text waits for the text to settle`() {
        assertEquals(SearchRules.SETTLE_MILLIS, SearchRules.delayMillis("dra"))
    }

    @Test
    fun `clearing waits for nothing`() {
        assertEquals(0L, SearchRules.delayMillis(""))
        assertEquals(0L, SearchRules.delayMillis("  "))
    }
}
