package moe.boundless.data.sources.runtime

import moe.boundless.core.model.CastMember
import moe.boundless.core.model.RelatedTitle
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.TitlePhoto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The title page extras of `mangaInfo`: banner, year, cast, photos, related titles and a trailer. */
class JsonSourceMapperExtrasTest {
    private fun read(json: String): SourceManga = checkNotNull(JsonSourceMapper.manga(jsonObject(json))) { "unreadable: $json" }

    @Test
    fun `reads every extra a source sends`() {
        val manga =
            read(
                """
                {"mangaId":"m","title":"Drama","banner":"https://x.test/b.jpg","year":"2024",
                 "cast":[{"name":"Ayeza","image":"https://x.test/a.jpg","role":"Mehreen","feed":"cast:/ayeza/"},{"name":"Bilal"}],
                 "photos":[{"url":"https://x.test/1.jpg","kind":"still"},{"url":"https://x.test/2.jpg","kind":"poster"}],
                 "related":[{"mangaId":"r1","title":"Other","image":"https://x.test/r.jpg","year":2019}],
                 "trailer":"https://x.test/t/master.m3u8"}
                """.trimIndent(),
            )

        assertEquals("https://x.test/b.jpg", manga.banner)
        assertEquals("2024", manga.year)
        assertEquals(
            listOf(CastMember("Ayeza", "https://x.test/a.jpg", "Mehreen", "cast:/ayeza/"), CastMember("Bilal")),
            manga.cast,
        )
        assertEquals(
            listOf(TitlePhoto("https://x.test/1.jpg"), TitlePhoto("https://x.test/2.jpg", TitlePhoto.Kind.Poster)),
            manga.photos,
        )
        assertEquals(listOf(RelatedTitle("r1", "Other", "https://x.test/r.jpg", "2019")), manga.related)
        assertEquals("https://x.test/t/master.m3u8", manga.trailer)
    }

    @Test
    fun `a title with no extras has none`() {
        val manga = read("""{"mangaId":"m","title":"Plain"}""")

        assertNull(manga.banner)
        assertNull(manga.year)
        assertTrue(manga.cast.isEmpty() && manga.photos.isEmpty() && manga.related.isEmpty())
        assertNull(manga.trailer)
    }

    @Test
    fun `wrong types drop the field and keep the title`() {
        val manga =
            read(
                """
                {"mangaId":"m","title":"Odd","banner":42,"year":true,"cast":"Ayeza","photos":{"url":"https://x.test/1.jpg"},
                 "related":[{"title":"no id"},{"mangaId":"m","title":"itself"},{"mangaId":7,"title":"Seven"}],
                 "trailer":"http://x.test/t.mp4"}
                """.trimIndent(),
            )

        assertEquals("Odd", manga.title)
        assertNull(manga.banner)
        assertNull(manga.year)
        assertTrue(manga.cast.isEmpty())
        assertTrue(manga.photos.isEmpty())
        // No id, and the title itself, are left out; a whole number id reads as text.
        assertEquals(listOf("7"), manga.related.map { it.mangaId })
        // Only https: the player loads a trailer with no header, so plain http is refused.
        assertNull(manga.trailer)
    }

    @Test
    fun `entries that are not web addresses lose their pictures, not their names`() {
        val manga =
            read(
                """{"mangaId":"m","cast":[{"name":"Ayeza","image":"/a.jpg"},{"role":"no name"}],"photos":[{"url":"data:x"}]}""",
            )

        assertEquals(listOf(CastMember("Ayeza")), manga.cast)
        assertTrue(manga.photos.isEmpty())
    }
}
