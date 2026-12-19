package moe.boundless.ui.app

import moe.boundless.ui.app.series.isPlainName
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeriesNamesTest {
    @Test
    fun `a name that only repeats the number is plain`() {
        assertTrue(isPlainName("Chapter 12", "12"))
        assertTrue(isPlainName("Ch. 12.5", "12.5"))
        assertTrue(isPlainName("episode 3", "3"))
    }

    @Test
    fun `a name with words of its own is kept`() {
        assertFalse(isPlainName("Chapter 12: The Duel", "12"))
        assertFalse(isPlainName("Chapter 13", "12"))
        assertFalse(isPlainName("The Duel", "12"))
    }
}
