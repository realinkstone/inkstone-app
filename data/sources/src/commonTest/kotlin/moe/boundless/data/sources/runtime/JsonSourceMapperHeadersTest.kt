package moe.boundless.data.sources.runtime

import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.SourceManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

/** How the headers of a title and of a chapter's pages are read, folded and filled in. */
class JsonSourceMapperHeadersTest {
    private fun manga(json: String): SourceManga = checkNotNull(JsonSourceMapper.manga(jsonObject(json))) { "unreadable: $json" }

    private fun content(json: String): ChapterContent =
        checkNotNull(JsonSourceMapper.chapterContent(jsonObject(json))) { "unreadable: $json" }

    @Test
    fun `a pages referer is folded into the headers as Referer`() {
        val pages = content("""{"pages":["https://cdn.example.com/1.jpg"],"referer":"https://example.com"}""")

        assertEquals(mapOf("Referer" to "https://example.com"), pages.headers)
    }

    @Test
    fun `an explicit pages Referer header wins over the convenience field`() {
        val pages =
            content(
                """{"pages":[],"referer":"https://example.com","headers":{"Referer":"https://cdn.example.com","X-Api-Key":"k"}}""",
            )

        assertEquals(mapOf("Referer" to "https://cdn.example.com", "X-Api-Key" to "k"), pages.headers)
    }

    @Test
    fun `a lower case referer header wins and Referer is written once`() {
        val pages = content("""{"pages":[],"referer":"https://example.com","headers":{"referer":"https://cdn.example.com"}}""")

        assertEquals(mapOf("referer" to "https://cdn.example.com"), pages.headers)
    }

    @Test
    fun `pages headers stay null when neither referer nor headers is set`() {
        assertNull(content("""{"pages":[]}""").headers)
    }

    @Test
    fun `a blank pages referer adds nothing`() {
        assertNull(content("""{"pages":[],"referer":""}""").headers)
        assertNull(content("""{"pages":[],"referer":"   "}""").headers)
        assertEquals(mapOf("X" to "1"), content("""{"pages":[],"referer":"","headers":{"X":"1"}}""").headers)
    }

    @Test
    fun `empty pages headers stay an empty map and not null`() {
        assertEquals(emptyMap(), content("""{"pages":[],"headers":{}}""").headers)
    }

    @Test
    fun `a referer of the wrong type makes the pages unreadable`() {
        assertNull(JsonSourceMapper.chapterContent(jsonObject("""{"pages":[],"referer":5}""")))
    }

    @Test
    fun `header values are read as text`() {
        val pages = content("""{"pages":[],"headers":{"X-Count":3,"X-On":true,"X-Name":"n"}}""")

        assertEquals(mapOf("X-Count" to "3", "X-On" to "true", "X-Name" to "n"), pages.headers)
    }

    @Test
    fun `headers that are not an object are ignored`() {
        assertNull(content("""{"pages":[],"headers":"Authorization: x"}""").headers)
        assertNull(manga("""{"mangaId":"m","headers":["a"]}""").headers)
    }

    @Test
    fun `a title level referer is folded into the headers`() {
        val manga = manga("""{"mangaId":"m1","title":"T","image":"https://cdn.example.com/c.jpg","referer":"https://example.com/"}""")

        assertEquals(mapOf("Referer" to "https://example.com/"), manga.headers)
    }

    @Test
    fun `an explicit title header wins per key`() {
        val manga =
            manga("""{"mangaId":"m1","referer":"https://example.com/","headers":{"Referer":"https://cdn.example.com/","X-K":"v"}}""")

        assertEquals(mapOf("Referer" to "https://cdn.example.com/", "X-K" to "v"), manga.headers)
    }

    @Test
    fun `title headers stay null when neither is set`() {
        assertNull(manga("""{"mangaId":"m1"}""").headers)
    }

    @Test
    fun `a blank or non text title referer adds nothing`() {
        assertNull(manga("""{"mangaId":"m1","referer":""}""").headers)
        assertNull(manga("""{"mangaId":"m1","referer":"  "}""").headers)
        assertNull(manga("""{"mangaId":"m1","referer":5}""").headers)
    }

    @Test
    fun `fallback headers merge in without overriding declared keys`() {
        val manga = manga("""{"mangaId":"m1","title":"T","referer":"https://example.com/"}""")

        val merged = manga.withFallbackHeaders(mapOf("Referer" to "https://other.example/", "Authorization" to "Basic abc"))

        assertEquals(mapOf("Referer" to "https://example.com/", "Authorization" to "Basic abc"), merged.headers)
    }

    @Test
    fun `a fallback with nothing new returns the same instance`() {
        val manga = manga("""{"mangaId":"m1","referer":"https://example.com/"}""")

        assertSame(manga, manga.withFallbackHeaders(mapOf("Referer" to "https://x/")))
    }

    @Test
    fun `a title with no headers takes the whole fallback`() {
        val merged = manga("""{"mangaId":"m1"}""").withFallbackHeaders(mapOf("Authorization" to "x"))

        assertEquals(mapOf("Authorization" to "x"), merged.headers)
    }

    @Test
    fun `no fallback leaves the title as it is`() {
        val manga = manga("""{"mangaId":"m1"}""")

        assertSame(manga, manga.withFallbackHeaders(null))
    }

    @Test
    fun `fallback headers keep the author and rating`() {
        val manga = manga("""{"mangaId":"m1","title":"Some Title","author":"Jane Doe","rating":4.5}""")

        val withHeaders = manga.withFallbackHeaders(mapOf("Authorization" to "x"))

        assertEquals("Jane Doe", withHeaders.author)
        assertEquals(4.5, withHeaders.communityRating)
        assertEquals(mapOf("Authorization" to "x"), withHeaders.headers)
    }

    @Test
    fun `pages without headers take the fallback`() {
        val pages = content("""{"pages":["https://cdn.example/1.jpg"]}""")

        assertEquals(mapOf("Authorization" to "x"), pages.withFallbackHeaders(mapOf("Authorization" to "x")).headers)
    }

    @Test
    fun `pages that declare headers keep them`() {
        val pages = content("""{"pages":["https://cdn.example/1.jpg"],"headers":{"X":"1"}}""")

        assertSame(pages, pages.withFallbackHeaders(mapOf("Authorization" to "x")))
    }

    @Test
    fun `pages with an empty header map are not given a fallback`() {
        val pages = content("""{"pages":[],"headers":{}}""")

        assertSame(pages, pages.withFallbackHeaders(mapOf("Authorization" to "x")))
    }

    @Test
    fun `no fallback leaves the pages as they are`() {
        val pages = content("""{"pages":[]}""")

        assertSame(pages, pages.withFallbackHeaders(null))
    }
}
