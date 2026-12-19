package moe.boundless.core.model.library

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ports of the `reading progress` group of `library_query_test.dart`. */
class LibraryStatsTest {
    @Test
    fun `progress adds the open chapter fraction on top of finished chapters`() {
        assertEquals(450, LibraryStats.progressPermille(known = 10, readCount = 4, openChapterFraction = 0.5))
    }

    @Test
    fun `progress is null for a missing or zero total and clamps at the top`() {
        assertNull(LibraryStats.progressPermille(known = null, readCount = 30, openChapterFraction = null))
        assertNull(LibraryStats.progressPermille(known = 0, readCount = 30, openChapterFraction = null))
        assertEquals(1000, LibraryStats.progressPermille(known = 10, readCount = 30, openChapterFraction = null))
    }

    @Test
    fun `an open chapter fraction outside zero to one is clamped`() {
        assertEquals(200, LibraryStats.progressPermille(known = 10, readCount = 1, openChapterFraction = 3.0))
        assertEquals(100, LibraryStats.progressPermille(known = 10, readCount = 1, openChapterFraction = -2.0))
    }

    @Test
    fun `unread count is zero while the total is unknown and never negative`() {
        assertEquals(0, LibraryStats.unreadCount(known = null, readCount = 3))
        assertEquals(7, LibraryStats.unreadCount(known = 10, readCount = 3))
        assertEquals(0, LibraryStats.unreadCount(known = 2, readCount = 3))
    }

    @Test
    fun `finished needs a known total and every chapter read`() {
        assertTrue(LibraryStats.isFinished(known = 10, readCount = 10))
        assertTrue(LibraryStats.isFinished(known = 10, readCount = 12))
        assertFalse(LibraryStats.isFinished(known = 10, readCount = 3))
        assertFalse(LibraryStats.isFinished(known = null, readCount = 3))
        assertFalse(LibraryStats.isFinished(known = 0, readCount = 3))
    }

    @Test
    fun `a read title is started or completed and never neither`() {
        assertTrue(LibraryStats.matchesProgress(LibraryProgressFilter.Started, known = 10, readCount = 3))
        assertTrue(LibraryStats.matchesProgress(LibraryProgressFilter.Started, known = null, readCount = 3))
        assertFalse(LibraryStats.matchesProgress(LibraryProgressFilter.Started, known = 10, readCount = 12))
        assertTrue(LibraryStats.matchesProgress(LibraryProgressFilter.Completed, known = 10, readCount = 12))
        assertTrue(LibraryStats.matchesProgress(LibraryProgressFilter.Completed, known = 10, readCount = 10))
        assertFalse(LibraryStats.matchesProgress(LibraryProgressFilter.Completed, known = 0, readCount = 0))
    }

    @Test
    fun `a library key round trips and splits on the first colon only`() {
        val series = SeriesRef("komga", "series:12:x")

        assertEquals("komga:series:12:x", libraryKey(series))
        assertEquals(series, seriesOfLibraryKey(libraryKey(series)))
        assertNull(seriesOfLibraryKey("nocolon"))
        assertNull(seriesOfLibraryKey(":m"))
        assertNull(seriesOfLibraryKey("s:"))
    }

    @Test
    fun `category names compare ignoring case and surrounding spaces`() {
        assertEquals(CategoryNames.key("  Action "), CategoryNames.key("action"))
        assertEquals("Action", CategoryNames.clean("  Action "))
        assertEquals("A category named \"Action\" already exists", CategoryNames.duplicateMessage(" Action "))
    }

    @Test
    fun `history is recorded unless the session or the source is incognito`() {
        assertTrue(shouldRecordHistory(sessionIncognitoActive = false, sourceAlwaysIncognito = false))
        assertFalse(shouldRecordHistory(sessionIncognitoActive = true, sourceAlwaysIncognito = false))
        assertFalse(shouldRecordHistory(sessionIncognitoActive = false, sourceAlwaysIncognito = true))
    }
}
