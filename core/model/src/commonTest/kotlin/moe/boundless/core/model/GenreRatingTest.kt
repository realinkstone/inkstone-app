package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A title's genres rate it, by whole labels only, in the languages the catalog covers. */
class GenreRatingTest {
    @Test
    fun `an adult genre rates a title restricted`() {
        for (label in listOf("Adult", "Hentai", "Smut", "Erotica", "Explicit Sex", "NSFW", "R-18", "R18", "18+", "+18", "Sexual Content")) {
            assertEquals(ContentRating.Restricted, contentRatingFromGenres(listOf("Action", label)), label)
        }
    }

    @Test
    fun `a suggestive genre rates a title mature`() {
        for (label in listOf("Mature", "Ecchi", "Nudity", "Sex Work", "Gore")) {
            assertEquals(ContentRating.Mature, contentRatingFromGenres(listOf("Romance", label)), label)
        }
    }

    @Test
    fun `the higher of two genres wins whatever their order`() {
        assertEquals(ContentRating.Restricted, contentRatingFromGenres(listOf("Ecchi", "Smut")))
        assertEquals(ContentRating.Restricted, contentRatingFromGenres(listOf("Smut", "Ecchi")))
    }

    @Test
    fun `a genre list with nothing sexual rates nothing`() {
        assertNull(contentRatingFromGenres(listOf("Action", "Fantasy", "Slice of Life", "Martial Arts", "Sci-Fi", "Seinen", "Harem")))
        assertNull(contentRatingFromGenres(emptyList()))
        assertNull(contentRatingFromGenres(listOf("", "   ")))
    }

    @Test
    fun `a word inside a longer label does not count`() {
        for (label in listOf(
            "Young Adult",
            "Adult Cast",
            "Adulthood",
            "Mature Themes Warning",
            "Immature",
            "Hentai Parody Club",
            "Rated 18 and over",
        )) {
            assertNull(genreRating(label), label)
        }
    }

    @Test
    fun `case and spacing are ignored and so are non breaking spaces`() {
        assertEquals(ContentRating.Restricted, genreRating("  ADULT  "))
        assertEquals(ContentRating.Restricted, genreRating("Adult Drama"))
        assertEquals(ContentRating.Restricted, genreRating("adult   drama"))
        assertEquals(ContentRating.Mature, genreRating("\tMature\n"))
    }

    @Test
    fun `labels in the other languages of the catalog rate too`() {
        assertEquals(ContentRating.Restricted, genreRating("Adulto"))
        assertEquals(ContentRating.Restricted, genreRating("Erótico"))
        assertEquals(ContentRating.Restricted, genreRating("Érotique"))
        assertEquals(ContentRating.Restricted, genreRating("Yetişkin"))
        assertEquals(ContentRating.Restricted, genreRating("Người lớn"))
        assertEquals(ContentRating.Restricted, genreRating("Dewasa"))
        assertEquals(ContentRating.Restricted, genreRating("ผู้ใหญ่"))
        assertEquals(ContentRating.Restricted, genreRating("للبالغين"))
        assertEquals(ContentRating.Mature, genreRating("Maduro"))
        assertEquals(ContentRating.Mature, genreRating("Olgun"))
        assertEquals(ContentRating.Mature, genreRating("Trưởng thành"))
        assertEquals(ContentRating.Mature, genreRating("Dewasa Muda"))
        assertEquals(ContentRating.Mature, genreRating("إيتشي"))
    }
}
