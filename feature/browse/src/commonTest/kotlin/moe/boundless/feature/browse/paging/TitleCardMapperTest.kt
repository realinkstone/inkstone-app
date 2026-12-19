package moe.boundless.feature.browse.paging

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TitleCardMapperTest {
    private val map = titleCardMapper("src")

    @Test
    fun `a slim record keeps only what a card needs`() {
        val manga =
            testManga(
                mangaId = "m1",
                title = "One",
                image = "https://cdn.example.com/1.jpg",
                headers = mapOf("Referer" to "https://example.com"),
                summary = "A long synopsis that the pager must not keep",
                tags = listOf("Action"),
                chapterCount = 12,
                completed = true,
                status = "Ongoing",
                contentRating = ContentRating.Mature,
                author = "Someone",
            )

        val title = manga.toLoadedTitle()

        assertEquals("m1", title.id)
        assertEquals("One", title.title)
        assertEquals("https://cdn.example.com/1.jpg", title.coverUrl)
        assertEquals(mapOf("Referer" to "https://example.com"), title.coverHeaders)
        assertEquals(ContentRating.Mature, title.contentRating)
        assertEquals("Ongoing", title.statusText)
        assertEquals(true, title.completed)
        assertEquals(12, title.chapterCount)
    }

    @Test
    fun `a card carries the cover with the source and its headers`() {
        val card =
            map(
                testManga("m1", image = "https://cdn.example.com/1.jpg", headers = mapOf("Referer" to "r")).toLoadedTitle(),
                true,
            )

        assertEquals(ImageRef(url = "https://cdn.example.com/1.jpg", sourceId = "src", headers = mapOf("Referer" to "r")), card.cover)
        assertEquals(true, card.coverBlurred)
    }

    @Test
    fun `a title with no cover or a blank one has no cover`() {
        assertNull(map(testManga("m1", image = null).toLoadedTitle(), false).cover)
        assertNull(map(testManga("m1", image = "").toLoadedTitle(), false).cover)
        assertNull(map(testManga("m1", image = "   ").toLoadedTitle(), false).cover)
    }

    @Test
    fun `the status text wins and the completed flag fills in when there is none`() {
        assertEquals(MangaStatus.Hiatus, map(testManga("m", status = "On Hiatus", completed = true).toLoadedTitle(), false).status)
        assertEquals(MangaStatus.Completed, map(testManga("m", status = null, completed = true).toLoadedTitle(), false).status)
        assertEquals(MangaStatus.Unknown, map(testManga("m", status = null, completed = false).toLoadedTitle(), false).status)
        assertEquals(MangaStatus.Unknown, map(testManga("m", status = "soon", completed = false).toLoadedTitle(), false).status)
    }

    @Test
    fun `a lead card carries the score and the first three genres and the synopsis`() {
        val manga =
            testManga(
                "m1",
                summary = "  A boy finds\n a door.\n\n  It leads   somewhere. ",
                tags = listOf(" Action ", "Fantasy", "Action", "", "Drama", "Romance"),
                communityRating = 9.2,
            )

        val card = map(manga.toLoadedTitle(withBlurb = true), false)

        assertEquals(9.2, card.score)
        assertEquals(listOf("Action", "Fantasy", "Drama"), card.genres)
        assertEquals("A boy finds a door. It leads somewhere.", card.blurb)
    }

    @Test
    fun `a card of the pager carries none of it and so the pager keeps no synopsis`() {
        val manga = testManga("m1", summary = "A synopsis", tags = listOf("Action"), communityRating = 9.2)

        val title = manga.toLoadedTitle()
        val card = map(title, false)

        assertNull(title.summary)
        assertNull(card.score)
        assertEquals(emptyList(), card.genres)
        assertNull(card.blurb)
    }

    @Test
    fun `a cover the content rules blur tells nothing of the title`() {
        val manga = testManga("m1", summary = "A synopsis", tags = listOf("Action"), communityRating = 9.2)

        val card = map(manga.toLoadedTitle(withBlurb = true), true)

        assertNull(card.score)
        assertEquals(emptyList(), card.genres)
        assertNull(card.blurb)
    }

    @Test
    fun `a lead card of a source that gave nothing more has nothing more`() {
        val card = map(testManga("m1", summary = "   ", tags = emptyList()).toLoadedTitle(withBlurb = true), false)

        assertNull(card.score)
        assertEquals(emptyList(), card.genres)
        assertNull(card.blurb)
    }

    @Test
    fun `a long synopsis is cut at a word and a short one is whole`() {
        val words = List(200) { "word$it" }.joinToString(" ")

        val cut = assertNotNull(map(testManga("m1", summary = words).toLoadedTitle(withBlurb = true), false).blurb)

        assertTrue(cut.length <= BLURB_CHARS)
        assertTrue(words.startsWith(cut))
        assertTrue(cut.last().isDigit(), "it ends on a whole word")
        assertEquals("Short.", map(testManga("m1", summary = "Short.").toLoadedTitle(withBlurb = true), false).blurb)
    }

    @Test
    fun `the rating and the chapter count come through`() {
        val card = map(testManga("m", chapterCount = 3, contentRating = ContentRating.Unknown).toLoadedTitle(), false)

        assertEquals(3, card.chapterCount)
        assertEquals(ContentRating.Unknown, card.rating)
    }
}
