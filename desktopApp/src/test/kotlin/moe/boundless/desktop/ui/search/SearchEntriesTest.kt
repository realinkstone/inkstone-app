package moe.boundless.desktop.ui.search

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SearchEntriesTest {
    private val fixtures = MintSearchFixtures

    @Test
    fun `a source that has both kinds is saved as the kind the reader searched for`() {
        assertEquals(SourceMedium.Comics, SearchEntries.libraryMedium(SourceMedium.Both, SearchContentKind.All))
        assertEquals(SourceMedium.Comics, SearchEntries.libraryMedium(SourceMedium.Both, SearchContentKind.Comics))
        assertEquals(SourceMedium.Novel, SearchEntries.libraryMedium(SourceMedium.Both, SearchContentKind.Novels))
        assertEquals(SourceMedium.Novel, SearchEntries.libraryMedium(SourceMedium.Novel, SearchContentKind.Comics))
        assertEquals(SourceMedium.Comics, SearchEntries.libraryMedium(SourceMedium.Comics, SearchContentKind.Novels))
    }

    @Test
    fun `a result is saved with what its card knows and no chapter total`() {
        val card =
            fixtures
                .card("a", "m9", "Nine", rating = ContentRating.Mature, status = MangaStatus.Completed)
                .copy(cover = ImageRef("https://example.com/c.png", "a", mapOf("Referer" to "https://example.com")))
        val entry = SearchEntries.toNewEntry(card, testInstalled("a", "Alpha Scans"), SearchContentKind.All)

        assertEquals(SeriesRef("a", "m9"), entry.series)
        assertEquals("Alpha Scans", entry.sourceLabel)
        assertEquals("Nine", entry.title)
        assertEquals("https://example.com/c.png", entry.coverUrl)
        assertEquals(mapOf("Referer" to "https://example.com"), entry.imageHeaders)
        assertEquals(ContentRating.Mature, entry.contentRating)
        assertEquals("completed", entry.status)
        assertEquals("completed", entry.subtitle)
        assertEquals(SourceMedium.Comics, entry.medium)
        assertNull(entry.knownChapterCount)
    }

    @Test
    fun `a result without a cover or a status saves neither`() {
        val card = fixtures.card("a", "m1", "One", status = MangaStatus.Unknown).copy(cover = null)
        val entry = SearchEntries.toNewEntry(card, testInstalled("a"), SearchContentKind.All)
        assertNull(entry.coverUrl)
        assertNull(entry.status)
    }
}
