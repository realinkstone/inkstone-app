package moe.boundless.data.sources.runtime

import moe.boundless.core.model.ChapterContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The optional `scrambled` key of `getChapterDetails`: the source asks the platform to put every page back in order. */
class JsonSourceMapperScrambledTest {
    private fun content(json: String): ChapterContent =
        checkNotNull(JsonSourceMapper.chapterContent(jsonObject(json))) { "unreadable: $json" }

    @Test
    fun `a true scrambled key is read`() {
        assertTrue(content("""{"pages":["https://cdn.example/1.jpg"],"scrambled":true}""").scrambled)
    }

    @Test
    fun `a false scrambled key is read as false`() {
        assertFalse(content("""{"pages":["https://cdn.example/1.jpg"],"scrambled":false}""").scrambled)
    }

    @Test
    fun `an absent scrambled key is false`() {
        assertFalse(content("""{"pages":["https://cdn.example/1.jpg"]}""").scrambled)
    }

    @Test
    fun `a null scrambled key is false`() {
        assertFalse(content("""{"pages":["https://cdn.example/1.jpg"],"scrambled":null}""").scrambled)
    }

    @Test
    fun `a string scrambled key is false and the chapter still maps`() {
        val result = content("""{"pages":["https://cdn.example/1.jpg","https://cdn.example/2.jpg"],"scrambled":"true"}""")

        assertFalse(result.scrambled)
        assertEquals(listOf("https://cdn.example/1.jpg", "https://cdn.example/2.jpg"), result.pages)
    }

    @Test
    fun `a number scrambled key is false and the chapter still maps`() {
        val result = content("""{"pages":["https://cdn.example/1.jpg"],"referer":"https://example.com","scrambled":1}""")

        assertFalse(result.scrambled)
        assertEquals(listOf("https://cdn.example/1.jpg"), result.pages)
        assertEquals(mapOf("Referer" to "https://example.com"), result.headers)
    }

    @Test
    fun `an object or a list scrambled key is false and the chapter still maps`() {
        assertFalse(content("""{"pages":["https://cdn.example/1.jpg"],"scrambled":{"on":true}}""").scrambled)
        assertEquals(listOf("a"), content("""{"pages":["a"],"scrambled":[true]}""").pages)
    }

    @Test
    fun `a chapter with text and the flag keeps both`() {
        val result = content("""{"pages":[],"text":"Once upon a time","scrambled":true}""")

        assertTrue(result.scrambled)
        assertEquals("Once upon a time", result.text)
    }

    @Test
    fun `the flag sits beside the referer and the headers`() {
        val result =
            content(
                """{"pages":["https://cdn.example/1.jpg"],"referer":"https://example.com","headers":{"X-Api-Key":"k"},"scrambled":true}""",
            )

        assertTrue(result.scrambled)
        assertEquals(mapOf("Referer" to "https://example.com", "X-Api-Key" to "k"), result.headers)
    }

    @Test
    fun `the flag survives filling in fallback headers`() {
        val filled =
            content("""{"pages":["https://cdn.example/1.jpg"],"scrambled":true}""").withFallbackHeaders(
                mapOf("Authorization" to "t"),
            )

        assertEquals(mapOf("Authorization" to "t"), filled.headers)
        assertTrue(filled.scrambled)
    }

    @Test
    fun `the flag survives when the fallback headers add nothing`() {
        val result = content("""{"pages":["https://cdn.example/1.jpg"],"headers":{"X":"1"},"scrambled":true}""")

        val same = result.withFallbackHeaders(mapOf("Authorization" to "t"))

        assertTrue(same.scrambled)
        assertEquals(mapOf("X" to "1"), same.headers)
    }

    @Test
    fun `an unscrambled chapter stays unscrambled after the fallback headers`() {
        assertFalse(content("""{"pages":["https://cdn.example/1.jpg"]}""").withFallbackHeaders(mapOf("Authorization" to "t")).scrambled)
    }
}
