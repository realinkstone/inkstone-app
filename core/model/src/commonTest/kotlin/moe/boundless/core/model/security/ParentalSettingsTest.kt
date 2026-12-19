package moe.boundless.core.model.security

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ParentalSettingsTest {
    private fun hours(
        start: Int,
        end: Int,
    ) = ParentalSettings(readingHoursEnabled = true, startMinute = start, endMinute = end)

    @Test
    fun `with the hours off every minute is inside`() {
        val off = ParentalSettings(readingHoursEnabled = false, startMinute = 600, endMinute = 601)
        assertTrue(off.isWithinReadingHours(0))
        assertTrue(off.isWithinReadingHours(1439))
    }

    @Test
    fun `a daytime window includes its start and excludes its end`() {
        val window = hours(480, 1320)
        assertFalse(window.isWithinReadingHours(479))
        assertTrue(window.isWithinReadingHours(480))
        assertTrue(window.isWithinReadingHours(1319))
        assertFalse(window.isWithinReadingHours(1320))
    }

    @Test
    fun `a window that ends before it starts spans midnight`() {
        val night = hours(1320, 360)
        assertTrue(night.isWithinReadingHours(1320))
        assertTrue(night.isWithinReadingHours(0))
        assertTrue(night.isWithinReadingHours(359))
        assertFalse(night.isWithinReadingHours(360))
        assertFalse(night.isWithinReadingHours(720))
    }

    @Test
    fun `a window that starts and ends together is empty`() {
        val empty = hours(600, 600)
        assertFalse(empty.isWithinReadingHours(600))
        assertFalse(empty.isWithinReadingHours(0))
        assertNull(empty.minutesToNextChange(0))
    }

    @Test
    fun `the next change is the nearer boundary and never zero`() {
        val window = hours(480, 1320)
        assertEquals(60, window.minutesToNextChange(420))
        assertEquals(10, window.minutesToNextChange(1310))
        assertEquals(1440 - 1320 + 480, window.minutesToNextChange(1320))
        assertEquals(840, window.minutesToNextChange(480))
        assertNull(ParentalSettings().minutesToNextChange(5))
    }

    @Test
    fun `a keyword matches inside a tag ignoring case`() {
        val settings = ParentalSettings(blockedKeywords = listOf("romance", "ntr"))
        assertTrue(settings.blocks(listOf("Action", "Romance/Comedy")))
        assertTrue(settings.blocks(listOf("NTR")))
        assertFalse(settings.blocks(listOf("Action", "Drama")))
    }

    @Test
    fun `no keywords or no tags block nothing and an adult source is always blocked`() {
        assertFalse(ParentalSettings().blocks(listOf("hentai")))
        assertFalse(ParentalSettings(blockedKeywords = listOf("x")).blocks(emptyList()))
        assertTrue(ParentalSettings().blocks(emptyList(), sourceIsAdult = true))
    }

    @Test
    fun `adding a keyword trims lowercases and ignores empties and repeats`() {
        val base = ParentalSettings(blockedKeywords = listOf("gore"))
        assertEquals(listOf("gore", "ecchi"), base.withKeyword("  Ecchi ").blockedKeywords)
        assertSame(base, base.withKeyword("   "))
        assertSame(base, base.withKeyword("GORE"))
        assertEquals(emptyList(), base.withoutKeyword("gore").blockedKeywords)
    }

    @Test
    fun `a first setup seeds the default list once and keeps a chosen one`() {
        assertEquals(ParentalDefaults.BLOCKED_KEYWORDS, ParentalSettings().seededForSetup().blockedKeywords)
        val chosen = ParentalSettings(blockedKeywords = listOf("gore"))
        assertSame(chosen, chosen.seededForSetup())
        assertEquals(25, ParentalDefaults.BLOCKED_KEYWORDS.size)
    }

    @Test
    fun `stored minutes are pulled into a day`() {
        val bounded = ParentalSettings(startMinute = -5, endMinute = 9000).bounded()
        assertEquals(0, bounded.startMinute)
        assertEquals(1439, bounded.endMinute)
    }
}
