package moe.boundless.data.sources.runtime

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The fields of a title as a source returns them. The header folding is in [JsonSourceMapperHeadersTest]. */
class JsonSourceMapperTest {
    private fun manga(json: String): SourceManga? = JsonSourceMapper.manga(jsonObject(json))

    /** A title that must be readable, so a null never passes an assertion about its fields by accident. */
    private fun read(json: String): SourceManga = checkNotNull(manga(json)) { "unreadable: $json" }

    @Test
    fun `a title reads the author and rating a source returns`() {
        val manga = read("""{"mangaId":"m1","title":"Some Title","author":"Jane Doe / John Roe","rating":4.7}""")

        assertEquals("Jane Doe / John Roe", manga.author)
        assertEquals(4.7, manga.communityRating)
    }

    @Test
    fun `a title leaves author and rating empty when the source declares neither`() {
        val manga = read("""{"mangaId":"m1","title":"Some Title"}""")

        assertNull(manga.author)
        assertNull(manga.communityRating)
    }

    @Test
    fun `an adult genre rates a title that sent no age rating`() {
        assertEquals(ContentRating.Restricted, read("""{"mangaId":"m","tags":["Action","Adult"]}""").contentRating)
        assertEquals(ContentRating.Mature, read("""{"mangaId":"m","tags":["Action","Ecchi"]}""").contentRating)
        assertNull(read("""{"mangaId":"m","tags":["Action","Fantasy","Young Adult"]}""").contentRating)
        assertNull(read("""{"mangaId":"m"}""").contentRating)
    }

    @Test
    fun `a genre raises the age rating a source sent and never lowers it`() {
        assertEquals(ContentRating.Restricted, read("""{"mangaId":"m","ageRating":16,"tags":["Smut"]}""").contentRating)
        assertEquals(ContentRating.Restricted, read("""{"mangaId":"m","ageRating":18,"tags":["Action"]}""").contentRating)
        assertEquals(ContentRating.Restricted, read("""{"mangaId":"m","ageRating":18,"tags":["Ecchi"]}""").contentRating)
        assertEquals(ContentRating.Mature, read("""{"mangaId":"m","ageRating":16,"tags":["Action"]}""").contentRating)
    }

    @Test
    fun `a title with only an id gets the defaults`() {
        val manga = read("""{"mangaId":"m1"}""")

        assertEquals(
            SourceManga(
                mangaId = "m1",
                title = "Untitled",
                image = null,
                headers = null,
                summary = null,
                tags = emptyList(),
                chapterCount = null,
                completed = false,
                publisher = null,
                status = null,
                contentRating = null,
                medium = null,
                author = null,
                communityRating = null,
                volumesId = null,
            ),
            manga,
        )
    }

    @Test
    fun `a title reads every field a source can return`() {
        val manga =
            read(
                """
                {"mangaId":"m1","title":"T","image":"https://cdn.example/c.jpg","desc":"About","tags":["Action","Drama"],
                 "chapters":12,"completed":true,"publisher":"Pub","status":"Ongoing","ageRating":18,"medium":"novel",
                 "author":"A","rating":3.5,"volumesId":"m1~volumes"}
                """.trimIndent(),
            )

        assertEquals("https://cdn.example/c.jpg", manga.image)
        assertEquals("About", manga.summary)
        assertEquals(listOf("Action", "Drama"), manga.tags)
        assertEquals(12, manga.chapterCount)
        assertEquals(true, manga.completed)
        assertEquals("Pub", manga.publisher)
        assertEquals("Ongoing", manga.status)
        assertEquals(ContentRating.Restricted, manga.contentRating)
        assertEquals(SourceMedium.Novel, manga.medium)
        assertEquals("m1~volumes", manga.volumesId)
    }

    @Test
    fun `a title without an id is unreadable`() {
        assertNull(manga("""{"title":"No id"}"""))
    }

    @Test
    fun `a title with a null id is unreadable and never becomes the id null`() {
        assertNull(manga("""{"mangaId":null,"title":"T"}"""))
    }

    @Test
    fun `a title whose id is an object or a list is unreadable`() {
        assertNull(manga("""{"mangaId":{"a":1},"title":"T"}"""))
        assertNull(manga("""{"mangaId":[1],"title":"T"}"""))
    }

    @Test
    fun `a number id is read as text`() {
        assertEquals("42", read("""{"mangaId":42}""").mangaId)
        assertEquals("4.5", read("""{"mangaId":4.5}""").mangaId)
    }

    @Test
    fun `desc wins over summary and summary is the fallback`() {
        assertEquals("from desc", read("""{"mangaId":"m","desc":"from desc","summary":"from summary"}""").summary)
        assertEquals("from summary", read("""{"mangaId":"m","summary":"from summary"}""").summary)
        assertEquals("from summary", read("""{"mangaId":"m","desc":null,"summary":"from summary"}""").summary)
    }

    @Test
    fun `a desc of the wrong type is not replaced by the summary`() {
        assertNull(manga("""{"mangaId":"m","desc":5,"summary":"from summary"}"""))
    }

    @Test
    fun `tags are read as text whatever their type`() {
        assertEquals(listOf("a", "1", "true", "null"), read("""{"mangaId":"m","tags":["a",1,true,null]}""").tags)
    }

    @Test
    fun `a chapter count with a fraction is cut off`() {
        assertEquals(12, read("""{"mangaId":"m","chapters":12.9}""").chapterCount)
    }

    @Test
    fun `the age rating maps to a content rating`() {
        assertNull(read("""{"mangaId":"m","ageRating":12}""").contentRating)
        assertEquals(ContentRating.Mature, read("""{"mangaId":"m","ageRating":16}""").contentRating)
        assertEquals(ContentRating.Restricted, read("""{"mangaId":"m","ageRating":18}""").contentRating)
    }

    @Test
    fun `only the word novel makes a title a novel`() {
        assertEquals(SourceMedium.Novel, read("""{"mangaId":"m","medium":"novel"}""").medium)
        assertEquals(SourceMedium.Comics, read("""{"mangaId":"m","medium":"comics"}""").medium)
        assertEquals(SourceMedium.Comics, read("""{"mangaId":"m","medium":"both"}""").medium)
        assertNull(read("""{"mangaId":"m"}""").medium)
    }

    @Test
    fun `a field of the wrong type makes the title unreadable`() {
        assertNull(manga("""{"mangaId":"m","title":5}"""))
        assertNull(manga("""{"mangaId":"m","image":{}}"""))
        assertNull(manga("""{"mangaId":"m","tags":"Action"}"""))
        assertNull(manga("""{"mangaId":"m","chapters":"12"}"""))
        assertNull(manga("""{"mangaId":"m","completed":"true"}"""))
        assertNull(manga("""{"mangaId":"m","ageRating":"18"}"""))
        assertNull(manga("""{"mangaId":"m","rating":true}"""))
        assertNull(manga("""{"mangaId":"m","author":["a"]}"""))
    }

    @Test
    fun `a title loses the spaces at its ends and a blank one is untitled`() {
        assertEquals("Secretly Strong", read("""{"mangaId":"m","title":" Secretly Strong \n"}""").title)
        assertEquals("Untitled", read("""{"mangaId":"m","title":"   "}""").title)
    }

    @Test
    fun `a null field reads as absent`() {
        val manga = read("""{"mangaId":"m","title":null,"image":null,"completed":null,"tags":null,"chapters":null}""")

        assertEquals("Untitled", manga.title)
        assertNull(manga.image)
        assertFalse(manga.completed)
        assertTrue(manga.tags.isEmpty())
        assertNull(manga.chapterCount)
    }
}
