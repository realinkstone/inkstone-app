package moe.boundless.feature.shell.resume

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.forLibrary
import moe.boundless.data.testing.testLibraryRow
import moe.boundless.feature.shell.SRC
import moe.boundless.feature.shell.record
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** The rows of the Mac sidebar's two sections, built from a record and from a library row. */
class QuickOpenRowsTest {
    private val signedOut = ShellGate.of(ContentRules().forLibrary(LibraryContentSettings()), emptyList())
    private val signedIn = ShellGate.of(ContentRules(signedIn = true).forLibrary(LibraryContentSettings()), emptyList())

    @Test
    fun `a Continue Reading row carries the title the chapter and the cover`() {
        val row = QuickOpenRows.continueRow(record("a", at = 1_000, number = 4.0, cover = "https://cdn.example.com/a.jpg"), signedOut)

        assertEquals("continue-ext|a", row.key)
        assertEquals(SeriesRef(SRC, "a"), row.series)
        assertEquals("Title a", row.title)
        assertEquals("Chapter 4", row.chapterLabel)
        assertEquals(0, row.newChapterCount)
        assertEquals(ImageRef("https://cdn.example.com/a.jpg", SRC, null), row.cover)
    }

    @Test
    fun `an Updates row carries the title the count and the cover with its headers`() {
        val source = testLibraryRow("a", sourceId = SRC, newCount = 3, title = "Saved a")
        val row = QuickOpenRows.updateRow(source.copy(coverHeaders = mapOf("Referer" to "https://site.example")), signedOut)

        assertEquals("update-ext|a", row.key)
        assertEquals("Saved a", row.title)
        assertEquals(3, row.newChapterCount)
        assertNull(row.chapterLabel)
        assertEquals(ImageRef("https://cdn.example.com/a.jpg", SRC, mapOf("Referer" to "https://site.example")), row.cover)
    }

    @Test
    fun `a Continue Reading row carries how far into the chapter the reader is and an Updates row none`() {
        assertEquals(0.4, QuickOpenRows.continueRow(record("a", at = 1, progress = 0.4), signedOut).progress)
        assertEquals(1.0, QuickOpenRows.continueRow(record("a", at = 1, progress = 1.7), signedOut).progress)
        assertNull(QuickOpenRows.updateRow(testLibraryRow("a", sourceId = SRC, newCount = 1), signedOut).progress)
    }

    @Test
    fun `the two rows of one title have different keys`() {
        val series = SeriesRef(SRC, "a")

        assertNotEquals(QuickOpenRows.continueKey(series), QuickOpenRows.updateKey(series))
    }

    @Test
    fun `a missing or blank cover address is no cover`() {
        assertNull(QuickOpenRows.continueRow(record("a", at = 1, cover = null), signedOut).cover)
        assertNull(QuickOpenRows.continueRow(record("a", at = 1, cover = "  "), signedOut).cover)
        assertNull(QuickOpenRows.updateRow(testLibraryRow("a", newCount = 1).copy(coverUrl = null), signedOut).cover)
    }

    @Test
    fun `a title the rules blur has no cover and a shown one has`() {
        val mature = record("a", at = 1, rating = ContentRating.Mature, cover = "https://cdn.example.com/a.jpg")
        val plain = record("b", at = 1, cover = "https://cdn.example.com/b.jpg")

        assertNull(QuickOpenRows.continueRow(mature, signedIn).cover)
        assertEquals("https://cdn.example.com/b.jpg", QuickOpenRows.continueRow(plain, signedIn).cover?.url)
        assertNull(QuickOpenRows.updateRow(testLibraryRow("a", newCount = 1, rating = ContentRating.Mature), signedIn).cover)
    }

    @Test
    fun `a manga id with a bar keeps its row key apart from another title`() {
        val one = QuickOpenRows.continueKey(SeriesRef("s", "a|b"))
        val other = QuickOpenRows.continueKey(SeriesRef("s", "a"))

        assertNotEquals(one, other)
    }
}
