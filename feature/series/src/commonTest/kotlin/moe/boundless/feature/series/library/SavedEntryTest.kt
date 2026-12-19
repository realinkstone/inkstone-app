package moe.boundless.feature.series.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val series = SeriesRef("src", "m1")
private val source = testInstalled(id = "src", name = "Source Name", medium = SourceMedium.Comics)

/** What the heart saves, built from the details of a title (design section 5.4). */
class SavedEntryTest {
    @Test
    fun `every field comes from the details and the source`() {
        val details =
            testManga(
                mangaId = "m1",
                title = "A Series",
                image = "https://cdn.example.com/cover.jpg",
                headers = mapOf("Referer" to "https://example.com"),
                tags = listOf("Action", "Drama"),
                status = "Ongoing",
                contentRating = ContentRating.Mature,
                medium = SourceMedium.Novel,
            )

        val entry = details.toNewEntry(series, source, knownChapterCount = 12)

        assertEquals(
            NewLibraryEntry(
                series = series,
                sourceLabel = "Source Name",
                title = "A Series",
                subtitle = "Ongoing",
                coverUrl = "https://cdn.example.com/cover.jpg",
                imageHeaders = mapOf("Referer" to "https://example.com"),
                genres = listOf("Action", "Drama"),
                contentRating = ContentRating.Mature,
                status = "Ongoing",
                medium = SourceMedium.Novel,
                knownChapterCount = 12,
            ),
            entry,
        )
    }

    @Test
    fun `a field the source left out is none`() {
        val entry = testManga(mangaId = "m1", image = null, headers = null).toNewEntry(series, source, knownChapterCount = null)

        assertNull(entry.coverUrl)
        assertNull(entry.imageHeaders)
        assertNull(entry.status)
        assertNull(entry.subtitle)
        assertNull(entry.contentRating)
        assertNull(entry.knownChapterCount)
        assertEquals(emptyList(), entry.genres)
        assertEquals(SourceMedium.Comics, entry.medium)
    }

    @Test
    fun `the completed flag alone saves the status Completed`() {
        val entry = testManga(mangaId = "m1", completed = true).toNewEntry(series, source, knownChapterCount = null)

        assertEquals("Completed", entry.status)
        assertEquals("Completed", entry.subtitle)
    }

    @Test
    fun `a blank status text counts as none`() {
        assertNull(testManga(mangaId = "m1", status = "  ").toNewEntry(series, source, knownChapterCount = null).status)
        assertEquals(
            "Completed",
            testManga(mangaId = "m1", status = "", completed = true).toNewEntry(series, source, knownChapterCount = null).status,
        )
    }

    @Test
    fun `the status text wins over the completed flag`() {
        assertEquals("Hiatus", testManga(mangaId = "m1", status = "Hiatus", completed = true).toNewEntry(series, source, null).status)
    }

    @Test
    fun `the medium of the title wins and else the one of the source`() {
        val both = testInstalled(id = "src", medium = SourceMedium.Both)

        assertEquals(SourceMedium.Comics, testManga(mangaId = "m1", medium = SourceMedium.Comics).toNewEntry(series, both, null).medium)
        assertEquals(SourceMedium.Both, testManga(mangaId = "m1", medium = null).toNewEntry(series, both, null).medium)
    }

    @Test
    fun `tags that repeat or are blank are dropped`() {
        val entry = testManga(mangaId = "m1", tags = listOf("A", "", "A", " ", "B")).toNewEntry(series, source, null)

        assertEquals(listOf("A", "B"), entry.genres)
    }

    @Test
    fun `a blank cover is none`() {
        assertNull(testManga(mangaId = "m1", image = " ").toNewEntry(series, source, null).coverUrl)
    }

    @Test
    fun `the title is filed on no shelf`() {
        assertEquals(emptySet(), testManga(mangaId = "m1").toNewEntry(series, source, null).categoryIds)
    }
}
