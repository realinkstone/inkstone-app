package moe.boundless.feature.series.chapters

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesHeaderMapperTest {
    @Test
    fun `the header takes every field from the details and the source`() {
        val details =
            testManga(
                mangaId = "m1",
                title = "A Series",
                image = "https://cdn.example.com/m1.jpg",
                headers = mapOf("Referer" to "https://example.com"),
                summary = "A story.",
                tags = listOf("Action", "Drama"),
                completed = false,
                publisher = "Pub",
                status = "ONGOING",
                contentRating = ContentRating.Mature,
                medium = SourceMedium.Novel,
                author = "A / B",
                communityRating = 8.5,
            )

        val header = details.toHeader("src", "Source Name", SourceMedium.Both, coverBlurred = true)

        assertEquals("A Series", header.title)
        assertEquals(ImageRef("https://cdn.example.com/m1.jpg", "src", mapOf("Referer" to "https://example.com")), header.cover)
        assertTrue(header.coverBlurred)
        assertEquals("A / B", header.author)
        assertEquals("A story.", header.synopsis)
        assertEquals(listOf("Action", "Drama"), header.tags)
        assertEquals(MangaStatus.Ongoing, header.status)
        assertEquals("Pub", header.publisher)
        assertEquals(ContentRating.Mature, header.rating)
        assertEquals(8.5, header.communityRating)
        assertEquals("Source Name", header.sourceName)
        assertEquals(SourceMedium.Novel, header.medium)
    }

    @Test
    fun `a field the source left out is null or empty`() {
        val header = testManga(image = null).toHeader("src", "Source", SourceMedium.Comics, coverBlurred = false)

        assertNull(header.cover)
        assertNull(header.author)
        assertNull(header.synopsis)
        assertNull(header.publisher)
        assertNull(header.rating)
        assertNull(header.communityRating)
        assertTrue(header.tags.isEmpty())
        assertEquals(MangaStatus.Unknown, header.status)
        assertFalse(header.coverBlurred)
    }

    @Test
    fun `blank text is the same as none`() {
        val header =
            testManga(
                image = "  ",
                author = " ",
                summary = "",
                publisher = "  ",
            ).toHeader("src", "Source", SourceMedium.Comics, false)

        assertNull(header.cover)
        assertNull(header.author)
        assertNull(header.synopsis)
        assertNull(header.publisher)
    }

    @Test
    fun `a completed flag is the status when the source sent no status text`() {
        val header = testManga(completed = true).toHeader("src", "Source", SourceMedium.Comics, false)

        assertEquals(MangaStatus.Completed, header.status)
    }

    @Test
    fun `the status text wins over the completed flag`() {
        val header = testManga(completed = true, status = "hiatus").toHeader("src", "Source", SourceMedium.Comics, false)

        assertEquals(MangaStatus.Hiatus, header.status)
    }

    @Test
    fun `a title with no medium of its own takes the one of its source`() {
        assertEquals(SourceMedium.Novel, testManga().toHeader("src", "Source", SourceMedium.Novel, false).medium)
        assertEquals(
            SourceMedium.Comics,
            testManga(medium = SourceMedium.Comics).toHeader("src", "Source", SourceMedium.Both, false).medium,
        )
    }

    @Test
    fun `a tag that repeats or is blank shows once or not at all`() {
        val header = testManga(tags = listOf("Action", " ", "Drama", "Action")).toHeader("src", "Source", SourceMedium.Comics, false)

        assertEquals(listOf("Action", "Drama"), header.tags)
    }
}
