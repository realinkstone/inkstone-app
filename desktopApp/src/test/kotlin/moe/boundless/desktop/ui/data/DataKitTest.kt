package moe.boundless.desktop.ui.data

import kotlin.test.Test
import kotlin.test.assertEquals

class DataKitTest {
    @Test
    fun `a size is worded in decimal units with one decimal under ten`() {
        assertEquals("0 B", DataText.bytes(0))
        assertEquals("999 B", DataText.bytes(999))
        assertEquals("1 KB", DataText.bytes(1_000))
        assertEquals("1.5 KB", DataText.bytes(1_500))
        assertEquals("12 KB", DataText.bytes(12_345))
        assertEquals("3 MB", DataText.bytes(3_000_000))
        assertEquals("5.3 GB", DataText.bytes(5_300_000_000))
        assertEquals("120 GB", DataText.bytes(120_000_000_000))
    }

    @Test
    fun `a count uses the singular for one and the plural for the rest`() {
        assertEquals("1 chapter", DataText.count(1, "chapter"))
        assertEquals("0 chapters", DataText.count(0, "chapter"))
        assertEquals("2 shelves", DataText.count(2, "shelf", "shelves"))
    }

    @Test
    fun `a time ago is worded from just now to a week and then by date`() {
        val now = 10_000_000_000L
        assertEquals("just now", DataText.relative(now - 20_000, now))
        assertEquals("1 minute ago", DataText.relative(now - 60_000, now))
        assertEquals("5 minutes ago", DataText.relative(now - 5 * 60_000, now))
        assertEquals("1 hour ago", DataText.relative(now - 60 * 60_000, now))
        assertEquals("3 hours ago", DataText.relative(now - 3 * 60 * 60_000, now))
        assertEquals("2 days ago", DataText.relative(now - 2 * 24 * 60 * 60_000L, now))
        // A clock that moved back is just now, never a negative time.
        assertEquals("just now", DataText.relative(now + 60_000, now))
    }
}
